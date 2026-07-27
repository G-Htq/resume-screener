package com.hr.screener.position;

import com.hr.screener.entity.Department;
import com.hr.screener.entity.ManpowerPlan;
import com.hr.screener.repository.DepartmentRepository;
import com.hr.screener.repository.ManpowerPlanRepository;
import com.hr.screener.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 编制管理服务。
 *
 * <p>职责：
 * <ul>
 *   <li>编制计划状态机：DRAFT -> APPROVED -> ACTIVE -> CLOSED，禁止跳跃</li>
 *   <li>编制明细行 CRUD 与缺口计算：gap = headcount - current</li>
 *   <li>按部门/岗位聚合缺口，供招聘需求超编判断</li>
 *   <li>乐观锁：基于 ManpowerPlan.version 校验并发更新</li>
 * </ul>
 */
@Service
public class ManpowerService {

    private final ManpowerPlanRepository plans;
    private final ManpowerLineRepository lines;
    private final DepartmentRepository departments;
    private final PositionRepository positions;

    public ManpowerService(ManpowerPlanRepository plans,
                           ManpowerLineRepository lines,
                           DepartmentRepository departments,
                           PositionRepository positions) {
        this.plans = plans;
        this.lines = lines;
        this.departments = departments;
        this.positions = positions;
    }

    // ==================== 计划状态机 ====================

    @Transactional
    public ManpowerPlan createPlan(Integer year, Integer month, String periodType,
                                   Long departmentId, String positionName,
                                   Integer headcount, String reason, Long createdBy) {
        Long tenantId = requireTenant();
        Department dept = departments.findByIdAndTenantId(departmentId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("部门不存在"));
        ManpowerPlan plan = new ManpowerPlan();
        plan.setYear(year);
        plan.setMonth(month);
        plan.setPeriodType(periodType == null ? "YEAR" : periodType);
        plan.setDepartment(dept);
        plan.setPositionName(positionName);
        plan.setHeadcount(headcount == null ? 0 : headcount);
        plan.setCurrentCount(0);
        plan.recalcGap();
        plan.setReason(reason);
        plan.setStatus("DRAFT");
        plan.setCreatedBy(createdBy);
        plan.setLifecycleStatus("ACTIVE");
        plan.setVersion(0);
        return plans.save(plan);
    }

    @Transactional
    public ManpowerPlan approvePlan(Long planId, Long approverId) {
        Long tenantId = requireTenant();
        ManpowerPlan plan = plans.findByIdAndTenantId(planId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("编制计划不存在"));
        if (!"DRAFT".equals(plan.getStatus())) {
            throw new IllegalStateException("只有草拟状态的编制计划可以审批，当前=" + plan.getStatus());
        }
        plan.setStatus("APPROVED");
        plan.setApprovedBy(approverId);
        plan.setApprovedAt(LocalDateTime.now());
        plan.setVersion(plan.getVersion() + 1);
        return plans.save(plan);
    }

    @Transactional
    public ManpowerPlan activatePlan(Long planId) {
        Long tenantId = requireTenant();
        ManpowerPlan plan = plans.findByIdAndTenantId(planId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("编制计划不存在"));
        if (!"APPROVED".equals(plan.getStatus())) {
            throw new IllegalStateException("只有已批准的编制计划可以启用，当前=" + plan.getStatus());
        }
        plan.setStatus("ACTIVE");
        plan.setVersion(plan.getVersion() + 1);
        return plans.save(plan);
    }

    @Transactional
    public ManpowerPlan closePlan(Long planId) {
        Long tenantId = requireTenant();
        ManpowerPlan plan = plans.findByIdAndTenantId(planId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("编制计划不存在"));
        if (!"ACTIVE".equals(plan.getStatus())) {
            throw new IllegalStateException("只有启用中的编制计划可以关闭，当前=" + plan.getStatus());
        }
        plan.setStatus("CLOSED");
        plan.setVersion(plan.getVersion() + 1);
        return plans.save(plan);
    }

    // ==================== 编制明细行 ====================

    @Transactional
    public ManpowerLine upsertLine(Long planId, Long departmentId, Long positionId,
                                    String employmentType, Integer headcount, String note) {
        Long tenantId = requireTenant();
        ManpowerPlan plan = plans.findByIdAndTenantId(planId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("编制计划不存在"));
        if (!"ACTIVE".equals(plan.getStatus()) && !"APPROVED".equals(plan.getStatus())) {
            throw new IllegalStateException("编制计划状态不允许修改明细行，当前=" + plan.getStatus());
        }
        Department dept = departments.findByIdAndTenantId(departmentId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("部门不存在"));
        Position position = null;
        String positionName;
        if (positionId != null) {
            position = positions.findByIdAndTenantId(positionId, tenantId)
                    .orElseThrow(() -> new IllegalArgumentException("岗位不存在"));
            positionName = position.getPositionName();
        } else {
            positionName = plan.getPositionName();
        }
        String empType = employmentType == null ? "FULL_TIME" : employmentType;
        ManpowerLine line = lines.findLine(tenantId, planId, departmentId, positionId, empType)
                .orElseGet(() -> {
                    ManpowerLine n = new ManpowerLine();
                    n.setPlanId(planId);
                    n.setDepartmentId(departmentId);
                    n.setPositionId(positionId);
                    n.setEmploymentType(empType);
                    return n;
                });
        line.setPositionName(positionName);
        if (headcount != null) line.setHeadcount(headcount);
        line.setNote(note);
        line.recalcGap();
        return lines.save(line);
    }

    /**
     * 根据当前在职人数刷新编制行的 current_count 与 gap_count。
     * 调用方需提供 (departmentId, positionId, currentCount) 列表。
     */
    @Transactional
    public int refreshCurrentCounts(Long planId, List<HeadcountSnapshot> snapshots) {
        Long tenantId = requireTenant();
        List<ManpowerLine> planLines = lines.findByTenantIdAndPlanIdAndLifecycleStatus(
                tenantId, planId, "ACTIVE");
        int updated = 0;
        for (ManpowerLine line : planLines) {
            int current = snapshots.stream()
                    .filter(s -> s.departmentId().equals(line.getDepartmentId())
                            && (line.getPositionId() == null
                                || line.getPositionId().equals(s.positionId())))
                    .mapToInt(HeadcountSnapshot::currentCount)
                    .sum();
            if (current != line.getCurrentCount()) {
                line.setCurrentCount(current);
                line.recalcGap();
                lines.save(line);
                updated++;
            }
        }
        // 同步刷新计划主表汇总
        ManpowerPlan plan = plans.findByIdAndTenantId(planId, tenantId).orElse(null);
        if (plan != null) {
            int totalHead = planLines.stream().mapToInt(ManpowerLine::getHeadcount).sum();
            int totalCurrent = planLines.stream().mapToInt(ManpowerLine::getCurrentCount).sum();
            plan.setHeadcount(totalHead);
            plan.setCurrentCount(totalCurrent);
            plan.recalcGap();
            plan.setVersion(plan.getVersion() + 1);
            plans.save(plan);
        }
        return updated;
    }

    @Transactional(readOnly = true)
    public List<ManpowerLine> listLines(Long planId) {
        Long tenantId = requireTenant();
        return lines.findByTenantIdAndPlanIdAndLifecycleStatus(tenantId, planId, "ACTIVE");
    }

    /**
     * 按部门聚合缺口，返回 gap > 0 的编制行；用于招聘需求超编判断。
     */
    @Transactional(readOnly = true)
    public List<ManpowerLine> listGapLinesByDepartment(Long departmentId) {
        Long tenantId = requireTenant();
        return lines.findByTenantIdAndDepartmentIdAndLifecycleStatus(tenantId, departmentId, "ACTIVE")
                .stream()
                .filter(l -> l.getGapCount() > 0)
                .toList();
    }

    @Transactional(readOnly = true)
    public int totalGapByDepartment(Long departmentId) {
        return listGapLinesByDepartment(departmentId).stream()
                .mapToInt(ManpowerLine::getGapCount)
                .sum();
    }

    @Transactional(readOnly = true)
    public Optional<ManpowerPlan> findActivePlan(Integer year, Integer month, Long departmentId) {
        Long tenantId = requireTenant();
        List<ManpowerPlan> candidates = plans.findByTenantIdAndDepartmentIdAndStatusAndLifecycleStatus(
                tenantId, departmentId, "ACTIVE", "ACTIVE");
        return candidates.stream()
                .filter(p -> year == null || year.equals(p.getYear()))
                .filter(p -> month == null || month == null || month.equals(p.getMonth()))
                .findFirst();
    }

    private Long requireTenant() {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) throw new IllegalStateException("缺少租户上下文");
        return tenantId;
    }

    /** 在职人数快照输入 */
    public record HeadcountSnapshot(Long departmentId, Long positionId, int currentCount) { }
}
