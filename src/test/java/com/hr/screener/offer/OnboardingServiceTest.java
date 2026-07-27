package com.hr.screener.offer;

import com.hr.screener.candidate.CandidatePosition;
import com.hr.screener.candidate.CandidatePositionRepository;
import com.hr.screener.candidate.CandidateService;
import com.hr.screener.entity.Department;
import com.hr.screener.entity.ManpowerPlan;
import com.hr.screener.entity.Offer;
import com.hr.screener.position.ManpowerLine;
import com.hr.screener.position.ManpowerLineRepository;
import com.hr.screener.repository.ManpowerPlanRepository;
import com.hr.screener.repository.OfferRepository;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 入职服务测试（E08）。
 *
 * <p>覆盖完成标准「入职回写编制 current_count + 1」：
 * <ul>
 *   <li>startOnboarding：Offer 必须 ACCEPTED，推进候选人岗位 OFFER_ACCEPTED -> ONBOARDING</li>
 *   <li>startOnboarding 幂等：同 offer 已有入职记录则直接返回</li>
 *   <li>submitMaterial：同 (onboarding, material_type) 重复提交走 update</li>
 *   <li>verifyMaterial：PENDING -> VERIFIED/REJECTED，可重复校验</li>
 *   <li>completeOnboarding：回写 ManpowerLine.current_count + 1，推进候选人岗位 ONBOARDING -> HIRED</li>
 *   <li>completeOnboarding 幂等：已 COMPLETED 直接返回</li>
 *   <li>markNoShow：推进候选人岗位 ONBOARDING -> NO_SHOW</li>
 *   <li>跨租户隔离</li>
 * </ul>
 */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import({CandidateService.class, OfferServiceV2.class})
class OnboardingServiceTest {

    @Autowired private OnboardingRepository onboardings;
    @Autowired private OnboardingMaterialRepository materials;
    @Autowired private OfferRepository offers;
    @Autowired private CandidatePositionRepository candidatePositions;
    @Autowired private CandidateService candidateService;
    @Autowired private ManpowerLineRepository manpowerLines;
    @Autowired private ManpowerPlanRepository manpowerPlans;
    @Autowired private OfferServiceV2 offerService;

    private OnboardingService service;
    private Long candidatePositionId;
    private Long offerId;
    private Long manpowerLineId;
    private Long manpowerPlanId;
    private Long departmentId;

    @BeforeEach
    void setup() {
        TenantContext.setTenantId(7L);

        // 创建部门
        Department dept = new Department();
        dept.setDeptCode("D001");
        dept.setDeptName("研发部");
        dept = persistDepartment(dept);
        departmentId = dept.getId();

        // 创建编制计划
        ManpowerPlan plan = new ManpowerPlan();
        plan.setYear(2026);
        plan.setMonth(1);
        plan.setDepartment(dept);
        plan.setPositionName("Java 工程师");
        plan.setHeadcount(5);
        plan.setCurrentCount(2);
        plan.setGapCount(3);
        plan.setStatus("APPROVED");
        plan.setPeriodType("YEAR");
        plan.setVersion(0);
        plan.setLifecycleStatus("ACTIVE");
        plan = manpowerPlans.save(plan);
        manpowerPlanId = plan.getId();

        // 创建编制行
        ManpowerLine line = new ManpowerLine();
        line.setPlanId(manpowerPlanId);
        line.setDepartmentId(departmentId);
        line.setPositionId(10L);
        line.setPositionName("Java 工程师");
        line.setEmploymentType("FULL_TIME");
        line.setHeadcount(5);
        line.setCurrentCount(2);
        line.recalcGap();
        line.setLifecycleStatus("ACTIVE");
        line = manpowerLines.save(line);
        manpowerLineId = line.getId();

        // 创建候选人岗位（处于 INTERVIEW_PASSED）
        CandidatePosition cp = new CandidatePosition();
        cp.setCandidateId(1L);
        cp.setPositionId(10L);
        cp.setPositionName("Java 工程师");
        cp.setStage("INTERVIEW_PASSED");
        cp.setVersion(0);
        candidatePositionId = candidatePositions.save(cp).getId();

        // 创建已发送并接受的 Offer
        Offer offer = offerService.createOffer(new OfferServiceV2.CreateOfferCommand(
                candidatePositionId, "Java 工程师", BigDecimal.valueOf(20000), 13, "五险一金",
                LocalDate.of(2026, 9, 1), 3, "北京", "FULL_TIME", 1L));
        offerService.submitForApproval(offer.getId(), "{}", 1L);
        offerService.approve(offer.getId(), 2L, "通过");
        offerService.generateDocument(new OfferServiceV2.GenerateDocumentCommand(offer.getId(), "PDF", "v1", 1L));
        // 设置部门关联
        Offer managed = offers.findById(offer.getId()).orElseThrow();
        managed.setDepartment(dept);
        offers.save(managed);
        offerService.send(new OfferServiceV2.SendOfferCommand(offer.getId(), "EMAIL", "test@example.com", null, 1L));
        offerService.accept(offer.getId(), 1L);
        offerId = offer.getId();

        service = new OnboardingService(onboardings, materials, offers, candidatePositions,
                candidateService, manpowerLines, manpowerPlans);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    // 直接持久化 Department（绕过 DepartmentRepository，使用 EntityManager）
    @Autowired
    private jakarta.persistence.EntityManager em;

    private Department persistDepartment(Department d) {
        em.persist(d);
        em.flush();
        return d;
    }

    // ===== startOnboarding 测试 =====

    @Test
    void startOnboarding_createsOnboardingAndAdvancesCp() {
        Onboarding ob = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));
        assertNotNull(ob.getId());
        assertEquals("PENDING", ob.getStatus());
        assertEquals(offerId, ob.getOfferId());
        assertEquals(candidatePositionId, ob.getCandidatePositionId());
        assertEquals(10L, ob.getPositionId());

        // 候选人岗位推进到 ONBOARDING
        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        assertEquals("ONBOARDING", cp.getStage());
    }

    @Test
    void startOnboarding_idempotentWhenAlreadyStarted() {
        Onboarding ob1 = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));
        Onboarding ob2 = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));
        assertEquals(ob1.getId(), ob2.getId());
    }

    @Test
    void startOnboarding_rejectsWhenOfferNotAccepted() {
        // 创建一个新的未接受 Offer
        CandidatePosition cp = new CandidatePosition();
        cp.setCandidateId(2L);
        cp.setPositionId(10L);
        cp.setPositionName("测试工程师");
        cp.setStage("INTERVIEW_PASSED");
        cp.setVersion(0);
        Long cpId2 = candidatePositions.save(cp).getId();

        Offer offer = offerService.createOffer(new OfferServiceV2.CreateOfferCommand(
                cpId2, "测试工程师", BigDecimal.valueOf(18000), 13, null,
                LocalDate.of(2026, 9, 1), 3, "北京", "FULL_TIME", 1L));
        // 未审批接受，直接启动入职应失败
        assertThrows(IllegalStateException.class,
                () -> service.startOnboarding(new OnboardingService.StartOnboardingCommand(offer.getId(), 1L)));
    }

    // ===== 材料管理测试 =====

    @Test
    void submitMaterial_createsNewMaterial() {
        Onboarding ob = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));
        OnboardingMaterial m = service.submitMaterial(new OnboardingService.SubmitMaterialCommand(
                ob.getId(), "ID_CARD", "id.jpg", "/files/id.jpg", "hash1", 1024L, "image/jpeg", 1L));
        assertNotNull(m.getId());
        assertEquals("ID_CARD", m.getMaterialType());
        assertEquals("PENDING", m.getVerifyStatus());
        assertEquals(1, m.getVersion());
    }

    @Test
    void submitMaterial_updatesExistingWhenSameType() {
        Onboarding ob = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));
        service.submitMaterial(new OnboardingService.SubmitMaterialCommand(
                ob.getId(), "ID_CARD", "id.jpg", "/files/id.jpg", "hash1", 1024L, "image/jpeg", 1L));
        OnboardingMaterial m2 = service.submitMaterial(new OnboardingService.SubmitMaterialCommand(
                ob.getId(), "ID_CARD", "id_v2.jpg", "/files/id_v2.jpg", "hash2", 2048L, "image/jpeg", 1L));

        // 同类型只一条记录，但 version 递增
        List<OnboardingMaterial> list = service.listMaterials(ob.getId());
        assertEquals(1, list.size());
        assertEquals("id_v2.jpg", list.get(0).getFileName());
        assertEquals(2, list.get(0).getVersion());
        // 提交后 verify_status 重置为 PENDING
        assertEquals("PENDING", list.get(0).getVerifyStatus());
    }

    @Test
    void verifyMaterial_transitionsToVerified() {
        Onboarding ob = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));
        OnboardingMaterial m = service.submitMaterial(new OnboardingService.SubmitMaterialCommand(
                ob.getId(), "ID_CARD", "id.jpg", "/files/id.jpg", "hash1", 1024L, "image/jpeg", 1L));
        OnboardingMaterial verified = service.verifyMaterial(m.getId(), "VERIFIED", 2L, null);
        assertEquals("VERIFIED", verified.getVerifyStatus());
        assertEquals(2L, verified.getVerifiedBy());
        assertNotNull(verified.getVerifiedAt());
    }

    @Test
    void verifyMaterial_transitionsToRejectedWithReason() {
        Onboarding ob = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));
        OnboardingMaterial m = service.submitMaterial(new OnboardingService.SubmitMaterialCommand(
                ob.getId(), "ID_CARD", "id.jpg", "/files/id.jpg", "hash1", 1024L, "image/jpeg", 1L));
        OnboardingMaterial rejected = service.verifyMaterial(m.getId(), "REJECTED", 2L, "图片模糊");
        assertEquals("REJECTED", rejected.getVerifyStatus());
        assertEquals("图片模糊", rejected.getRejectReason());
    }

    @Test
    void verifyMaterial_rejectsInvalidStatus() {
        Onboarding ob = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));
        OnboardingMaterial m = service.submitMaterial(new OnboardingService.SubmitMaterialCommand(
                ob.getId(), "ID_CARD", "id.jpg", "/files/id.jpg", "hash1", 1024L, "image/jpeg", 1L));
        assertThrows(IllegalArgumentException.class,
                () -> service.verifyMaterial(m.getId(), "PENDING", 2L, null));
    }

    // ===== completeOnboarding 测试（核心：回写编制） =====

    @Test
    void completeOnboarding_writesBackManpowerLineAndAdvancesCp() {
        Onboarding ob = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));

        // 完成前的编制行
        ManpowerLine beforeLine = manpowerLines.findById(manpowerLineId).orElseThrow();
        int beforeCurrent = beforeLine.getCurrentCount();
        int beforeGap = beforeLine.getGapCount();

        Onboarding completed = service.completeOnboarding(ob.getId(), 1001L, "EMP001",
                LocalDate.of(2026, 9, 1), 1L);

        assertEquals("COMPLETED", completed.getStatus());
        assertEquals(1001L, completed.getEmployeeId());
        assertEquals("EMP001", completed.getEmployeeCode());
        assertEquals(manpowerLineId, completed.getManpowerLineId());
        assertEquals(manpowerPlanId, completed.getManpowerPlanId());

        // 编制行 current_count + 1
        ManpowerLine afterLine = manpowerLines.findById(manpowerLineId).orElseThrow();
        assertEquals(beforeCurrent + 1, afterLine.getCurrentCount());
        assertEquals(beforeGap - 1, afterLine.getGapCount());

        // 编制计划汇总刷新
        ManpowerPlan plan = manpowerPlans.findById(manpowerPlanId).orElseThrow();
        assertEquals(beforeCurrent + 1, plan.getCurrentCount());

        // 候选人岗位推进到 HIRED
        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        assertEquals("HIRED", cp.getStage());
    }

    @Test
    void completeOnboarding_idempotentWhenAlreadyCompleted() {
        Onboarding ob = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));
        service.completeOnboarding(ob.getId(), 1001L, "EMP001", LocalDate.of(2026, 9, 1), 1L);
        // 第二次调用应该幂等返回
        Onboarding result = service.completeOnboarding(ob.getId(), 1002L, "EMP002",
                LocalDate.of(2026, 9, 2), 2L);
        assertEquals("COMPLETED", result.getStatus());

        // 编制行只 +1 一次
        ManpowerLine line = manpowerLines.findById(manpowerLineId).orElseThrow();
        assertEquals(3, line.getCurrentCount()); // 初始 2，回写后 3
    }

    @Test
    void completeOnboarding_rejectsWhenNoShow() {
        Onboarding ob = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));
        service.markNoShow(ob.getId(), 1L, "未到岗");
        assertThrows(IllegalStateException.class,
                () -> service.completeOnboarding(ob.getId(), 1001L, "EMP001", LocalDate.of(2026, 9, 1), 1L));
    }

    // ===== markNoShow 测试 =====

    @Test
    void markNoShow_advancesCpToNoShow() {
        Onboarding ob = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));
        Onboarding result = service.markNoShow(ob.getId(), 1L, "候选人放弃");
        assertEquals("NO_SHOW", result.getStatus());
        assertEquals("候选人放弃", result.getNoShowReason());

        // 候选人岗位推进到 NO_SHOW
        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        assertEquals("NO_SHOW", cp.getStage());
    }

    @Test
    void markNoShow_idempotentWhenAlreadyNoShow() {
        Onboarding ob = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));
        service.markNoShow(ob.getId(), 1L, "未到岗");
        Onboarding result = service.markNoShow(ob.getId(), 2L, "再次标记");
        assertEquals("NO_SHOW", result.getStatus());

        // 编制行不回写
        ManpowerLine line = manpowerLines.findById(manpowerLineId).orElseThrow();
        assertEquals(2, line.getCurrentCount());
    }

    @Test
    void markNoShow_rejectsWhenAlreadyCompleted() {
        Onboarding ob = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));
        service.completeOnboarding(ob.getId(), 1001L, "EMP001", LocalDate.of(2026, 9, 1), 1L);
        assertThrows(IllegalStateException.class,
                () -> service.markNoShow(ob.getId(), 1L, "尝试标记"));
    }

    // ===== cancel 测试 =====

    @Test
    void cancel_transitionsToCancelled() {
        Onboarding ob = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));
        Onboarding result = service.cancel(ob.getId(), 1L, "取消入职");
        assertEquals("CANCELLED", result.getStatus());
        assertEquals("取消入职", result.getCancelledReason());
    }

    @Test
    void cancel_idempotentWhenAlreadyCancelled() {
        Onboarding ob = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));
        service.cancel(ob.getId(), 1L, "取消");
        Onboarding result = service.cancel(ob.getId(), 2L, "再次取消");
        assertEquals("CANCELLED", result.getStatus());
    }

    @Test
    void cancel_rejectsWhenAlreadyCompleted() {
        Onboarding ob = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));
        service.completeOnboarding(ob.getId(), 1001L, "EMP001", LocalDate.of(2026, 9, 1), 1L);
        assertThrows(IllegalStateException.class,
                () -> service.cancel(ob.getId(), 1L, "尝试取消"));
    }

    // ===== 跨租户隔离 =====

    @Test
    void crossTenantAccess_rejectsForeignTenantOnboarding() {
        Onboarding ob = service.startOnboarding(new OnboardingService.StartOnboardingCommand(offerId, 1L));
        TenantContext.setTenantId(8L);
        assertThrows(IllegalArgumentException.class, () -> service.getOnboarding(ob.getId()));
        assertThrows(IllegalArgumentException.class,
                () -> service.completeOnboarding(ob.getId(), 1001L, "EMP001", LocalDate.of(2026, 9, 1), 1L));
    }
}
