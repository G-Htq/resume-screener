package com.hr.screener.position;

import com.hr.screener.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * 岗位主档服务。
 *
 * <p>职责：
 * <ul>
 *   <li>岗位 CRUD（position_code 发布后不可修改）</li>
 *   <li>岗位-部门分配关系管理</li>
 *   <li>停用岗位：仅改 lifecycle_status=DELETED，不能物理删除</li>
 * </ul>
 */
@Service
public class PositionService {

    private final PositionRepository positions;
    private final PositionAssignmentRepository assignments;

    public PositionService(PositionRepository positions,
                           PositionAssignmentRepository assignments) {
        this.positions = positions;
        this.assignments = assignments;
    }

    @Transactional
    public Position create(String positionCode, String positionName, String jobFamily,
                           String level, String description) {
        Long tenantId = requireTenant();
        if (positions.existsByTenantIdAndPositionCode(tenantId, positionCode)) {
            throw new IllegalArgumentException("岗位编码已存在: " + positionCode);
        }
        Position p = new Position();
        p.setPositionCode(positionCode);
        p.setPositionName(positionName);
        p.setJobFamily(jobFamily);
        p.setLevel(level);
        p.setDescription(description);
        p.setLifecycleStatus("ACTIVE");
        return positions.save(p);
    }

    @Transactional
    public Position update(Long positionId, String positionName, String jobFamily,
                           String level, String description) {
        Long tenantId = requireTenant();
        Position p = positions.findByIdAndTenantId(positionId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("岗位不存在"));
        if ("DELETED".equals(p.getLifecycleStatus())) {
            throw new IllegalStateException("已停用的岗位不能修改");
        }
        // position_code 发布后不可修改
        if (positionName != null) p.setPositionName(positionName);
        if (jobFamily != null) p.setJobFamily(jobFamily);
        if (level != null) p.setLevel(level);
        if (description != null) p.setDescription(description);
        return positions.save(p);
    }

    @Transactional
    public Position deactivate(Long positionId) {
        Long tenantId = requireTenant();
        Position p = positions.findByIdAndTenantId(positionId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("岗位不存在"));
        p.setLifecycleStatus("DELETED");
        return positions.save(p);
    }

    @Transactional(readOnly = true)
    public Optional<Position> findByCode(String positionCode) {
        Long tenantId = requireTenant();
        return positions.findByTenantIdAndPositionCode(tenantId, positionCode);
    }

    @Transactional(readOnly = true)
    public List<Position> listActive() {
        Long tenantId = requireTenant();
        return positions.findByTenantIdAndLifecycleStatusOrderByPositionCodeAsc(tenantId, "ACTIVE");
    }

    @Transactional(readOnly = true)
    public List<Position> listByFamily(String jobFamily) {
        Long tenantId = requireTenant();
        return positions.findByTenantIdAndJobFamilyAndLifecycleStatus(tenantId, jobFamily, "ACTIVE");
    }

    // ==================== 岗位-部门分配 ====================

    @Transactional
    public PositionAssignment assignToDepartment(Long positionId, Long departmentId, Integer headcountDefault) {
        Long tenantId = requireTenant();
        positions.findByIdAndTenantId(positionId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("岗位不存在"));
        PositionAssignment existing = assignments
                .findByTenantIdAndPositionIdAndDepartmentId(tenantId, positionId, departmentId)
                .orElse(null);
        if (existing != null) {
            if (headcountDefault != null) existing.setHeadcountDefault(headcountDefault);
            existing.setLifecycleStatus("ACTIVE");
            return assignments.save(existing);
        }
        PositionAssignment a = new PositionAssignment();
        a.setPositionId(positionId);
        a.setDepartmentId(departmentId);
        a.setHeadcountDefault(headcountDefault == null ? 1 : headcountDefault);
        a.setLifecycleStatus("ACTIVE");
        return assignments.save(a);
    }

    @Transactional
    public void unassignFromDepartment(Long positionId, Long departmentId) {
        Long tenantId = requireTenant();
        assignments.findByTenantIdAndPositionIdAndDepartmentId(tenantId, positionId, departmentId)
                .ifPresent(a -> {
                    a.setLifecycleStatus("DELETED");
                    assignments.save(a);
                });
    }

    @Transactional(readOnly = true)
    public List<PositionAssignment> listAssignmentsByDepartment(Long departmentId) {
        Long tenantId = requireTenant();
        return assignments.findByTenantIdAndDepartmentIdAndLifecycleStatus(
                tenantId, departmentId, "ACTIVE");
    }

    @Transactional(readOnly = true)
    public List<PositionAssignment> listAssignmentsByPosition(Long positionId) {
        Long tenantId = requireTenant();
        return assignments.findByTenantIdAndPositionIdAndLifecycleStatus(
                tenantId, positionId, "ACTIVE");
    }

    private Long requireTenant() {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) throw new IllegalStateException("缺少租户上下文");
        return tenantId;
    }
}
