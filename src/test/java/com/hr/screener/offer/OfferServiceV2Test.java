package com.hr.screener.offer;

import com.hr.screener.candidate.CandidatePosition;
import com.hr.screener.candidate.CandidatePositionRepository;
import com.hr.screener.candidate.CandidateService;
import com.hr.screener.entity.Offer;
import com.hr.screener.recruitment.ApprovalInstance;
import com.hr.screener.recruitment.ApprovalInstanceRepository;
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
 * Offer 服务测试（E08）。
 *
 * <p>覆盖完成标准「未批准不可发送、邮件 messageId 必填、accept/decline/expire 幂等」：
 * <ul>
 *   <li>createOffer：候选人岗位必须 INTERVIEW_PASSED，自动推进到 OFFER_APPROVING</li>
 *   <li>submitForApproval -> approve -> send 完整状态机</li>
 *   <li>send：未批准抛异常；EMAIL 必须有 messageId，否则抛异常不流转</li>
 *   <li>send 幂等：同 offer + 同 channel + 同 business_version 已投递则直接返回</li>
 *   <li>accept/decline/expire 幂等</li>
 *   <li>跨租户隔离</li>
 * </ul>
 */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import({CandidateService.class})
class OfferServiceV2Test {

    @Autowired private OfferRepository offers;
    @Autowired private OfferDocumentRepository documents;
    @Autowired private OfferDeliveryRepository deliveries;
    @Autowired private ApprovalInstanceRepository approvals;
    @Autowired private CandidatePositionRepository candidatePositions;
    @Autowired private CandidateService candidateService;

    private Long candidatePositionId;
    private OfferServiceV2 service;

    @BeforeEach
    void setup() {
        TenantContext.setTenantId(7L);
        CandidatePosition cp = new CandidatePosition();
        cp.setCandidateId(1L);
        cp.setPositionId(10L);
        cp.setPositionName("Java 工程师");
        cp.setStage("INTERVIEW_PASSED");
        cp.setVersion(0);
        candidatePositionId = candidatePositions.save(cp).getId();
        service = newServiceWithForcedMessageId("msg-test-001");
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    // ===== createOffer 测试 =====

    @Test
    void createOffer_createsDraftAndAdvancesCpToOfferApproving() {
        Offer offer = service.createOffer(newCmd());
        assertNotNull(offer.getId());
        assertEquals("DRAFT", offer.getOfferStatus());
        assertEquals(BigDecimal.valueOf(20000), offer.getSalaryBase());

        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        assertEquals("OFFER_APPROVING", cp.getStage());
    }

    @Test
    void createOffer_rejectsWhenCandidatePositionNotInterviewPassed() {
        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        cp.setStage("SHORTLISTED");
        candidatePositions.save(cp);
        assertThrows(IllegalStateException.class, () -> service.createOffer(newCmd()));
    }

    @Test
    void createOffer_rejectsWhenSalaryBaseNotPositive() {
        OfferServiceV2.CreateOfferCommand cmd = new OfferServiceV2.CreateOfferCommand(
                candidatePositionId, "Java 工程师", BigDecimal.ZERO, 13, null,
                LocalDate.of(2026, 9, 1), 3, "北京", "FULL_TIME", 1L);
        assertThrows(IllegalArgumentException.class, () -> service.createOffer(cmd));
    }

    @Test
    void createOffer_crossTenantIsolation() {
        TenantContext.setTenantId(8L);
        // 在 8L 租户下创建一个 cp，但用 7L 的 cpId 调用会查不到
        assertThrows(IllegalArgumentException.class, () -> service.createOffer(newCmd()));
    }

    // ===== 审批测试 =====

    @Test
    void submitForApproval_transitionsToApproving() {
        Offer offer = service.createOffer(newCmd());
        ApprovalInstance approval = service.submitForApproval(offer.getId(), "{}", 1L);
        assertEquals("PENDING", approval.getStatus());
        assertEquals("OFFER", approval.getBusinessType());

        Offer updated = offers.findById(offer.getId()).orElseThrow();
        assertEquals("APPROVING", updated.getOfferStatus());
        assertNotNull(updated.getApprovalInstanceId());
    }

    @Test
    void approve_transitionsToApprovedAndAdvancesCp() {
        Offer offer = createApprovedOffer();
        assertEquals("APPROVED", offer.getOfferStatus());

        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        assertEquals("OFFER_APPROVED", cp.getStage());
    }

    @Test
    void approve_idempotentWhenAlreadyApproved() {
        Offer offer = createApprovedOffer();
        Offer result = service.approve(offer.getId(), 2L, "二次审批");
        assertEquals("APPROVED", result.getOfferStatus());
    }

    @Test
    void reject_transitionsToRejected() {
        Offer offer = service.createOffer(newCmd());
        service.submitForApproval(offer.getId(), "{}", 1L);
        Offer rejected = service.reject(offer.getId(), 2L, "薪酬超出预算");
        assertEquals("REJECTED", rejected.getOfferStatus());
        assertEquals("薪酬超出预算", rejected.getRejectReason());
    }

    @Test
    void reject_idempotentWhenAlreadyRejected() {
        Offer offer = service.createOffer(newCmd());
        service.submitForApproval(offer.getId(), "{}", 1L);
        service.reject(offer.getId(), 2L, "薪酬超出预算");
        Offer result = service.reject(offer.getId(), 3L, "再次拒绝");
        assertEquals("REJECTED", result.getOfferStatus());
    }

    // ===== 文档生成测试 =====

    @Test
    void generateDocument_requiresApprovedStatus() {
        Offer offer = service.createOffer(newCmd());
        OfferServiceV2.GenerateDocumentCommand docCmd = new OfferServiceV2.GenerateDocumentCommand(
                offer.getId(), "PDF", "v1", 1L);
        assertThrows(IllegalStateException.class, () -> service.generateDocument(docCmd));
    }

    @Test
    void generateDocument_createsNewVersionEachTime() {
        Offer offer = createApprovedOffer();
        OfferServiceV2.GenerateDocumentCommand cmd = new OfferServiceV2.GenerateDocumentCommand(
                offer.getId(), "PDF", "v1", 1L);
        OfferDocument doc1 = service.generateDocument(cmd);
        OfferDocument doc2 = service.generateDocument(cmd);
        assertEquals(1, doc1.getVersion());
        assertEquals(2, doc2.getVersion());
        assertEquals(doc1.getId(), doc2.getPrevVersionId());
    }

    // ===== send 测试（核心：未批准不可发送 + messageId 必填） =====

    @Test
    void send_rejectsWhenNotApproved() {
        Offer offer = service.createOffer(newCmd()); // DRAFT
        OfferServiceV2.SendOfferCommand cmd = new OfferServiceV2.SendOfferCommand(
                offer.getId(), "EMAIL", "test@example.com", null, 1L);
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> service.send(cmd));
        assertTrue(ex.getMessage().contains("未批准"));
    }

    @Test
    void send_rejectsWhenEmailMessageIdIsNull() {
        Offer offer = createApprovedOffer();
        service.generateDocument(new OfferServiceV2.GenerateDocumentCommand(offer.getId(), "PDF", "v1", 1L));
        // 切换到 sendEmail 返回 null 的服务
        OfferServiceV2 failingService = newServiceWithForcedMessageId(null);
        OfferServiceV2.SendOfferCommand cmd = new OfferServiceV2.SendOfferCommand(
                offer.getId(), "EMAIL", "test@example.com", null, 1L);
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> failingService.send(cmd));
        assertTrue(ex.getMessage().contains("messageId"));

        // 状态不流转
        Offer unchanged = offers.findById(offer.getId()).orElseThrow();
        assertEquals("APPROVED", unchanged.getOfferStatus());
        assertTrue(deliveries.findByTenantIdAndOfferId(7L, offer.getId()).isEmpty());
    }

    @Test
    void send_rejectsWhenNoDocumentGenerated() {
        Offer offer = createApprovedOffer();
        // 没有生成文档，直接发送应失败
        OfferServiceV2.SendOfferCommand cmd = new OfferServiceV2.SendOfferCommand(
                offer.getId(), "EMAIL", "test@example.com", null, 1L);
        assertThrows(IllegalStateException.class, () -> service.send(cmd));
    }

    @Test
    void send_successWritesDeliveryAndAdvancesCp() {
        Offer offer = createApprovedOffer();
        service.generateDocument(new OfferServiceV2.GenerateDocumentCommand(offer.getId(), "PDF", "v1", 1L));

        Offer sent = service.send(new OfferServiceV2.SendOfferCommand(
                offer.getId(), "EMAIL", "test@example.com", null, 1L));

        assertEquals("SENT", sent.getOfferStatus());
        assertEquals("msg-test-001", sent.getSentMessageId());
        assertNotNull(sent.getSentAt());

        // 验证投递记录
        List<OfferDelivery> deliveriesList = deliveries.findByTenantIdAndOfferId(7L, offer.getId());
        assertEquals(1, deliveriesList.size());
        OfferDelivery delivery = deliveriesList.get(0);
        assertEquals("EMAIL", delivery.getChannel());
        assertEquals("msg-test-001", delivery.getMessageId());
        assertEquals("SENT", delivery.getStatus());

        // 候选人岗位推进到 OFFER_SENT
        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        assertEquals("OFFER_SENT", cp.getStage());
    }

    @Test
    void send_idempotentWhenSameChannelAndVersionAlreadyDelivered() {
        Offer offer = createApprovedOffer();
        service.generateDocument(new OfferServiceV2.GenerateDocumentCommand(offer.getId(), "PDF", "v1", 1L));
        OfferServiceV2.SendOfferCommand cmd = new OfferServiceV2.SendOfferCommand(
                offer.getId(), "EMAIL", "test@example.com", null, 1L);

        service.send(cmd);
        // 第二次调用应该幂等返回
        Offer result = service.send(cmd);
        assertEquals("SENT", result.getOfferStatus());

        // 只有一条投递记录
        assertEquals(1, deliveries.findByTenantIdAndOfferId(7L, offer.getId()).size());
    }

    // ===== accept / decline / expire 测试（幂等） =====

    @Test
    void accept_transitionsToAcceptedAndAdvancesCp() {
        Offer offer = createSentOffer();
        Offer accepted = service.accept(offer.getId(), 1L);
        assertEquals("ACCEPTED", accepted.getOfferStatus());
        assertNotNull(accepted.getAcceptedAt());

        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        assertEquals("OFFER_ACCEPTED", cp.getStage());
    }

    @Test
    void accept_idempotentWhenAlreadyAccepted() {
        Offer offer = createSentOffer();
        service.accept(offer.getId(), 1L);
        Offer result = service.accept(offer.getId(), 2L);
        assertEquals("ACCEPTED", result.getOfferStatus());
    }

    @Test
    void accept_rejectsWhenNotSent() {
        Offer offer = createApprovedOffer();
        assertThrows(IllegalStateException.class, () -> service.accept(offer.getId(), 1L));
    }

    @Test
    void decline_transitionsToDeclined() {
        Offer offer = createSentOffer();
        Offer declined = service.decline(offer.getId(), 1L, "薪资不满意");
        assertEquals("DECLINED", declined.getOfferStatus());
        assertEquals("薪资不满意", declined.getRejectReason());
    }

    @Test
    void decline_idempotentWhenAlreadyDeclined() {
        Offer offer = createSentOffer();
        service.decline(offer.getId(), 1L, "薪资不满意");
        Offer result = service.decline(offer.getId(), 2L, "再次拒绝");
        assertEquals("DECLINED", result.getOfferStatus());
    }

    @Test
    void expire_transitionsToExpired() {
        Offer offer = createSentOffer();
        Offer expired = service.expire(offer.getId(), 1L, "候选人 7 天未回复");
        assertEquals("EXPIRED", expired.getOfferStatus());
        assertEquals("候选人 7 天未回复", expired.getRejectReason());
    }

    @Test
    void expire_idempotentWhenAlreadyExpired() {
        Offer offer = createSentOffer();
        service.expire(offer.getId(), 1L, "超时");
        Offer result = service.expire(offer.getId(), 2L, "再次超时");
        assertEquals("EXPIRED", result.getOfferStatus());
    }

    @Test
    void acceptAndDeclineMutuallyExclusive() {
        Offer offer = createSentOffer();
        service.accept(offer.getId(), 1L);
        // 已 ACCEPTED 后再 decline 应抛异常
        assertThrows(IllegalStateException.class, () -> service.decline(offer.getId(), 1L, "尝试拒绝"));
    }

    // ===== 跨租户隔离 =====

    @Test
    void crossTenantAccess_rejectsForeignTenantOffer() {
        Offer offer = createSentOffer();
        // 切换到其他租户
        TenantContext.setTenantId(8L);
        assertThrows(IllegalArgumentException.class, () -> service.getOffer(offer.getId()));
        assertThrows(IllegalArgumentException.class, () -> service.accept(offer.getId(), 1L));
    }

    @Test
    void listByStatus_onlyReturnsCurrentTenantOffers() {
        Offer offer = createSentOffer();
        // 切换到 8L 租户创建一个 offer
        TenantContext.setTenantId(8L);
        CandidatePosition cp8 = new CandidatePosition();
        cp8.setCandidateId(1L);
        cp8.setPositionId(10L);
        cp8.setPositionName("Java 工程师");
        cp8.setStage("INTERVIEW_PASSED");
        cp8.setVersion(0);
        Long cpId8 = candidatePositions.save(cp8).getId();
        Offer offer8 = service.createOffer(new OfferServiceV2.CreateOfferCommand(
                cpId8, "Java 工程师", BigDecimal.valueOf(25000), 13, null,
                LocalDate.of(2026, 9, 1), 3, "上海", "FULL_TIME", 1L));

        // 切回 7L，只看到自己的 offer
        TenantContext.setTenantId(7L);
        List<Offer> result = service.listByStatus("SENT");
        assertEquals(1, result.size());
        assertEquals(offer.getId(), result.get(0).getId());
    }

    // ===== 辅助方法 =====

    /** 创建一个已审批通过的 Offer */
    private Offer createApprovedOffer() {
        Offer offer = service.createOffer(newCmd());
        service.submitForApproval(offer.getId(), "{}", 1L);
        return service.approve(offer.getId(), 2L, "审批通过");
    }

    /** 创建一个已发送的 Offer */
    private Offer createSentOffer() {
        Offer offer = createApprovedOffer();
        service.generateDocument(new OfferServiceV2.GenerateDocumentCommand(offer.getId(), "PDF", "v1", 1L));
        return service.send(new OfferServiceV2.SendOfferCommand(
                offer.getId(), "EMAIL", "test@example.com", null, 1L));
    }

    private OfferServiceV2.CreateOfferCommand newCmd() {
        return new OfferServiceV2.CreateOfferCommand(
                candidatePositionId, "Java 工程师", BigDecimal.valueOf(20000), 13, "五险一金",
                LocalDate.of(2026, 9, 1), 3, "北京", "FULL_TIME", 1L);
    }

    /**
     * 构造一个覆写 sendEmail 的子类实例，强制返回指定 messageId（null 表示模拟发送失败）。
     */
    private OfferServiceV2 newServiceWithForcedMessageId(String forcedMessageId) {
        return new OfferServiceV2(offers, documents, deliveries, approvals,
                candidatePositions, candidateService) {
            @Override
            protected String sendEmail(Offer offer, OfferDocument doc, String recipient) {
                return forcedMessageId;
            }
        };
    }
}
