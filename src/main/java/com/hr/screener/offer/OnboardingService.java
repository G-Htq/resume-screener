package com.hr.screener.offer;

import com.hr.screener.candidate.CandidatePosition;
import com.hr.screener.candidate.CandidatePositionRepository;
import com.hr.screener.candidate.CandidateService;
import com.hr.screener.candidate.CandidateService.TransitionCommand;
import com.hr.screener.entity.ManpowerPlan;
import com.hr.screener.entity.Offer;
import com.hr.screener.position.ManpowerLine;
import com.hr.screener.position.ManpowerLineRepository;
import com.hr.screener.repository.ManpowerPlanRepository;
import com.hr.screener.repository.OfferRepository;
import com.hr.screener.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 入职服务 — 材料收集 + 完成入职回写编制。
 *
 * <p>状态机：PENDING -> IN_PROGRESS -> COMPLETED/NO_SHOW/CANCELLED
 *
 * <p>核心约束（E08 完成标准）：
 * <ul>
 *   <li>入职必须在 Offer ACCEPTED 之后启动。</li>
 *   <li>completeOnboarding 回写 ManpowerLine.current_count + 1（同步刷新 plan 汇总）。</li>
 *   <li>推进候选人岗位 ONBOARDING -> HIRED。</li>
 *   <li>NO_SHOW 推进候选人岗位 ONBOARDING -> NO_SHOW。</li>
 *   <li>材料校验状态可重复切换（PENDING/VERIFIED/REJECTED）。</li>
 *   <li>跨租户隔离。</li>
 * </ul>
 */
@Service
public class OnboardingService {

    private static final Logger log = LoggerFactory.getLogger(OnboardingService.class);

    private final OnboardingRepository onboardings;
    private final OnboardingMaterialRepository materials;
    private final OfferRepository offers;
    private final CandidatePositionRepository candidatePositions;
    private final CandidateService candidateService;
    private final ManpowerLineRepository manpowerLines;
    private final ManpowerPlanRepository manpowerPlans;

    public OnboardingService(OnboardingRepository onboardings,
                             OnboardingMaterialRepository materials,
                             OfferRepository offers,
                             CandidatePositionRepository candidatePositions,
                             CandidateService candidateService,
                             ManpowerLineRepository manpowerLines,
                             ManpowerPlanRepository manpowerPlans) {
        this.onboardings = onboardings;
        this.materials = materials;
        this.offers = offers;
        this.candidatePositions = candidatePositions;
        this.candidateService = candidateService;
        this.manpowerLines = manpowerLines;
        this.manpowerPlans = manpowerPlans;
    }

    // ==================== 启动入职 ====================

    /**
     * 启动入职：Offer 必须 ACCEPTED。
     * 创建 Onboarding（PENDING），推进候选人岗位 OFFER_ACCEPTED -> ONBOARDING。
     * 幂等：同 offer 已有入职记录则直接返回。
     */
    @Transactional
    public Onboarding startOnboarding(StartOnboardingCommand cmd) {
        Long tenantId = requireTenant();
        Offer offer = offers.findByIdAndTenantId(cmd.offerId(), tenantId)
                .orElseThrow(() -> new IllegalArgumentException("Offer 不存在: " + cmd.offerId()));
        if (!"ACCEPTED".equals(offer.getOfferStatus())) {
            throw new IllegalStateException("只有 ACCEPTED 状态的 Offer 可启动入职，当前=" + offer.getOfferStatus());
        }

        // 幂等：同 offer 已有入职记录
        Optional<Onboarding> existing = onboardings.findByTenantIdAndOfferId(tenantId, offer.getId());
        if (existing.isPresent()) {
            log.info("启动入职幂等返回：offerId={}, onboardingId={}", offer.getId(), existing.get().getId());
            return existing.get();
        }

        CandidatePosition cp = candidatePositions.findByIdAndTenantId(offer.getCandidatePositionId(), tenantId)
                .orElseThrow(() -> new IllegalArgumentException("候选人岗位记录不存在"));

        Onboarding ob = new Onboarding();
        ob.setOfferId(offer.getId());
        ob.setCandidatePositionId(offer.getCandidatePositionId());
        ob.setCandidateId(cp.getCandidateId());
        ob.setPositionId(offer.getPositionId());
        if (offer.getDepartment() != null) {
            ob.setDepartmentId(offer.getDepartment().getId());
        }
        ob.setEmploymentType(offer.getEmploymentType());
        ob.setExpectedEntryDate(offer.getExpectedEntryDate());
        ob.setStatus("PENDING");
        ob.setVersion(0);
        ob.setCreatedBy(cmd.operatedBy());
        ob = onboardings.save(ob);

        // 推进候选人岗位 OFFER_ACCEPTED -> ONBOARDING
        candidateService.transition(offer.getCandidatePositionId(),
                new TransitionCommand("ONBOARDING", "START_ONBOARDING", null, cmd.operatedBy()));

        log.info("入职启动: tenantId={}, onboardingId={}, offerId={}", tenantId, ob.getId(), offer.getId());
        return ob;
    }

    /**
     * 标记入职为进行中（候选人开始提交材料）。
     * 幂等：已 IN_PROGRESS 直接返回。
     */
    @Transactional
    public Onboarding markInProgress(Long onboardingId, Long operatedBy) {
        Onboarding ob = loadOnboarding(onboardingId);
        if ("IN_PROGRESS".equals(ob.getStatus())) {
            return ob;
        }
        if (!"PENDING".equals(ob.getStatus())) {
            throw new IllegalStateException("只有 PENDING 状态可标记进行中，当前=" + ob.getStatus());
        }
        ob.setStatus("IN_PROGRESS");
        ob.setVersion(ob.getVersion() + 1);
        return onboardings.save(ob);
    }

    // ==================== 材料管理 ====================

    /**
     * 提交材料：同 (onboarding, material_type) 已存在则更新，否则新建。
     * 提交后 verify_status 重置为 PENDING。
     */
    @Transactional
    public OnboardingMaterial submitMaterial(SubmitMaterialCommand cmd) {
        Long tenantId = requireTenant();
        Onboarding ob = loadOnboarding(cmd.onboardingId());
        if ("COMPLETED".equals(ob.getStatus()) || "CANCELLED".equals(ob.getStatus())
                || "NO_SHOW".equals(ob.getStatus())) {
            throw new IllegalStateException("入职已结束，不能提交材料，当前=" + ob.getStatus());
        }

        Optional<OnboardingMaterial> existing = materials.findByTenantIdAndOnboardingIdAndMaterialType(
                tenantId, ob.getId(), cmd.materialType());
        OnboardingMaterial m;
        if (existing.isPresent()) {
            m = existing.get();
        } else {
            m = new OnboardingMaterial();
            m.setOnboardingId(ob.getId());
            m.setMaterialType(cmd.materialType());
        }
        m.setFileName(cmd.fileName());
        m.setFilePath(cmd.filePath());
        m.setFileHash(cmd.fileHash());
        m.setFileSize(cmd.fileSize());
        m.setMimeType(cmd.mimeType());
        m.setUploadedBy(cmd.uploadedBy());
        m.setUploadedAt(LocalDateTime.now());
        m.setVerifyStatus("PENDING");
        m.setVerifiedBy(null);
        m.setVerifiedAt(null);
        m.setRejectReason(null);
        m.setVersion(m.getVersion() + 1);
        return materials.save(m);
    }

    /**
     * 校验材料：PENDING -> VERIFIED/REJECTED。可重复校验，状态可切换。
     */
    @Transactional
    public OnboardingMaterial verifyMaterial(Long materialId, String verifyStatus, Long verifiedBy, String rejectReason) {
        Long tenantId = requireTenant();
        OnboardingMaterial m = materials.findByIdAndTenantId(materialId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("材料不存在: " + materialId));
        if (!"VERIFIED".equals(verifyStatus) && !"REJECTED".equals(verifyStatus)) {
            throw new IllegalArgumentException("verify_status 仅支持 VERIFIED/REJECTED，当前=" + verifyStatus);
        }
        m.setVerifyStatus(verifyStatus);
        m.setVerifiedBy(verifiedBy);
        m.setVerifiedAt(LocalDateTime.now());
        m.setRejectReason("REJECTED".equals(verifyStatus) ? rejectReason : null);
        m.setVersion(m.getVersion() + 1);
        return materials.save(m);
    }

    // ==================== 完成入职（回写编制） ====================

    /**
     * 完成入职：
     * <ul>
     *   <li>状态 PENDING/IN_PROGRESS -> COMPLETED。</li>
     *   <li>回写 ManpowerLine.current_count + 1（若找到匹配行）。</li>
     *   <li>同步刷新 ManpowerPlan 汇总。</li>
     *   <li>推进候选人岗位 ONBOARDING -> HIRED。</li>
     * </ul>
     * 幂等：已 COMPLETED 直接返回。
     */
    @Transactional
    public Onboarding completeOnboarding(Long onboardingId, Long employeeId, String employeeCode,
                                          LocalDate actualEntryDate, Long operatedBy) {
        Long tenantId = requireTenant();
        Onboarding ob = loadOnboarding(onboardingId);
        if ("COMPLETED".equals(ob.getStatus())) {
            return ob; // 幂等
        }
        if ("NO_SHOW".equals(ob.getStatus()) || "CANCELLED".equals(ob.getStatus())) {
            throw new IllegalStateException("已" + ob.getStatus() + "的入职不可完成");
        }

        ob.setEmployeeId(employeeId);
        ob.setEmployeeCode(employeeCode);
        ob.setActualEntryDate(actualEntryDate);
        ob.setStatus("COMPLETED");
        ob.setCompletedAt(LocalDateTime.now());
        ob.setCompletedBy(operatedBy);
        ob.setVersion(ob.getVersion() + 1);

        // 回写编制：找到匹配的 ManpowerLine，current_count + 1
        ManpowerLine line = findManpowerLineForOnboarding(tenantId, ob);
        if (line != null) {
            line.setCurrentCount(line.getCurrentCount() + 1);
            line.recalcGap();
            manpowerLines.save(line);
            ob.setManpowerLineId(line.getId());
            ob.setManpowerPlanId(line.getPlanId());
            // 同步刷新 plan 汇总
            refreshPlanSummary(tenantId, line.getPlanId());
            log.info("入职回写编制: onboardingId={}, lineId={}, currentCount={}, gap={}",
                    ob.getId(), line.getId(), line.getCurrentCount(), line.getGapCount());
        } else {
            log.warn("入职未找到匹配编制行，跳过回写: onboardingId={}, positionId={}, employmentType={}",
                    ob.getId(), ob.getPositionId(), ob.getEmploymentType());
        }
        onboardings.save(ob);

        // 推进候选人岗位 ONBOARDING -> HIRED
        candidateService.transition(ob.getCandidatePositionId(),
                new TransitionCommand("HIRED", "COMPLETE_ONBOARDING", null, operatedBy));
        return ob;
    }

    /**
     * 标记未到岗：ONBOARDING -> NO_SHOW。
     * 幂等：已 NO_SHOW 直接返回。
     */
    @Transactional
    public Onboarding markNoShow(Long onboardingId, Long operatedBy, String reason) {
        Long tenantId = requireTenant();
        Onboarding ob = loadOnboarding(onboardingId);
        if ("NO_SHOW".equals(ob.getStatus())) {
            return ob; // 幂等
        }
        if ("COMPLETED".equals(ob.getStatus()) || "CANCELLED".equals(ob.getStatus())) {
            throw new IllegalStateException("已" + ob.getStatus() + "的入职不可标记未到岗");
        }
        ob.setStatus("NO_SHOW");
        ob.setNoShowAt(LocalDateTime.now());
        ob.setNoShowReason(reason);
        ob.setVersion(ob.getVersion() + 1);
        onboardings.save(ob);

        // 推进候选人岗位 ONBOARDING -> NO_SHOW
        candidateService.transition(ob.getCandidatePositionId(),
                new TransitionCommand("NO_SHOW", "MARK_NO_SHOW", reason, operatedBy));
        return ob;
    }

    /**
     * 取消入职：任意非终态 -> CANCELLED。
     * 幂等：已 CANCELLED 直接返回。
     */
    @Transactional
    public Onboarding cancel(Long onboardingId, Long operatedBy, String reason) {
        Onboarding ob = loadOnboarding(onboardingId);
        if ("CANCELLED".equals(ob.getStatus())) {
            return ob;
        }
        if ("COMPLETED".equals(ob.getStatus()) || "NO_SHOW".equals(ob.getStatus())) {
            throw new IllegalStateException("已" + ob.getStatus() + "的入职不可取消");
        }
        ob.setStatus("CANCELLED");
        ob.setCancelledAt(LocalDateTime.now());
        ob.setCancelledReason(reason);
        ob.setVersion(ob.getVersion() + 1);
        return onboardings.save(ob);
    }

    // ==================== 查询 ====================

    @Transactional(readOnly = true)
    public Onboarding getOnboarding(Long onboardingId) {
        return loadOnboarding(onboardingId);
    }

    @Transactional(readOnly = true)
    public Onboarding getByOfferId(Long offerId) {
        Long tenantId = requireTenant();
        return onboardings.findByTenantIdAndOfferId(tenantId, offerId)
                .orElseThrow(() -> new IllegalArgumentException("Offer " + offerId + " 没有关联的入职记录"));
    }

    @Transactional(readOnly = true)
    public List<OnboardingMaterial> listMaterials(Long onboardingId) {
        Long tenantId = requireTenant();
        return materials.findByTenantIdAndOnboardingId(tenantId, onboardingId);
    }

    @Transactional(readOnly = true)
    public List<Onboarding> listByStatus(String status) {
        Long tenantId = requireTenant();
        return onboardings.findByTenantIdAndStatus(tenantId, status);
    }

    // ==================== 内部工具 ====================

    private Long requireTenant() {
        Long t = TenantContext.getTenantId();
        if (t == null) {
            throw new IllegalStateException("TenantContext 未设置 tenantId");
        }
        return t;
    }

    private Onboarding loadOnboarding(Long onboardingId) {
        Long tenantId = requireTenant();
        return onboardings.findByIdAndTenantId(onboardingId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("入职记录不存在: " + onboardingId));
    }

    /**
     * 查找入职对应的编制行。
     * 规则：在同租户 ACTIVE 计划中，找 (departmentId, positionId, employmentType) 匹配的行。
     * 取第一个匹配的行（生产环境应更精确匹配）。
     */
    private ManpowerLine findManpowerLineForOnboarding(Long tenantId, Onboarding ob) {
        if (ob.getPositionId() == null) {
            return null;
        }
        // 查找所有 ACTIVE 编制行，匹配 positionId + employmentType
        List<ManpowerLine> allLines = manpowerLines
                .findByTenantIdAndDepartmentIdAndLifecycleStatus(tenantId, ob.getDepartmentId(), "ACTIVE");
        for (ManpowerLine line : allLines) {
            if (Objects.equals(line.getPositionId(), ob.getPositionId())
                    && Objects.equals(line.getEmploymentType(), ob.getEmploymentType())
                    && line.getGapCount() > 0) {
                return line;
            }
        }
        // 退化匹配：不考虑 gap，只要 positionId + employmentType 匹配
        for (ManpowerLine line : allLines) {
            if (Objects.equals(line.getPositionId(), ob.getPositionId())
                    && Objects.equals(line.getEmploymentType(), ob.getEmploymentType())) {
                return line;
            }
        }
        return null;
    }

    /**
     * 刷新编制计划汇总：总 headcount、current_count、gap_count。
     */
    private void refreshPlanSummary(Long tenantId, Long planId) {
        ManpowerPlan plan = manpowerPlans.findByIdAndTenantId(planId, tenantId).orElse(null);
        if (plan == null) return;
        List<ManpowerLine> lines = manpowerLines.findByTenantIdAndPlanIdAndLifecycleStatus(tenantId, planId, "ACTIVE");
        int totalHead = lines.stream().mapToInt(ManpowerLine::getHeadcount).sum();
        int totalCurrent = lines.stream().mapToInt(ManpowerLine::getCurrentCount).sum();
        plan.setHeadcount(totalHead);
        plan.setCurrentCount(totalCurrent);
        plan.recalcGap();
        plan.setVersion(plan.getVersion() + 1);
        manpowerPlans.save(plan);
    }

    // ==================== 命令记录 ====================

    public record StartOnboardingCommand(Long offerId, Long operatedBy) { }

    public record SubmitMaterialCommand(
            Long onboardingId,
            String materialType,
            String fileName,
            String filePath,
            String fileHash,
            Long fileSize,
            String mimeType,
            Long uploadedBy) { }
}
