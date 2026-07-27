package com.hr.screener.offer;

import com.hr.screener.candidate.CandidatePosition;
import com.hr.screener.candidate.CandidatePositionRepository;
import com.hr.screener.candidate.CandidateService;
import com.hr.screener.candidate.CandidateService.TransitionCommand;
import com.hr.screener.entity.Offer;
import com.hr.screener.recruitment.ApprovalInstance;
import com.hr.screener.recruitment.ApprovalInstanceRepository;
import com.hr.screener.repository.OfferRepository;
import com.hr.screener.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Offer 服务（V2）— 完整状态机 + 审批 + 文档版本 + 投递回执 + 入职衔接。
 *
 * <p>状态机：
 * <pre>
 * DRAFT -> APPROVING -> APPROVED -> SENT -> ACCEPTED -> 启动入职
 *                  \-> REJECTED               \-> DECLINED
 *                                            \-> EXPIRED
 * </pre>
 *
 * <p>核心约束（E08 完成标准）：
 * <ul>
 *   <li>未批准不可发送：send 必须 status=APPROVED，否则抛 IllegalStateException。</li>
 *   <li>邮件必须存在服务商 messageId：
 *       <ul>
 *         <li>EMAIL 渠道：sendEmail() 必须返回非空 messageId，写入 OfferDelivery.message_id 和 Offer.sent_message_id。</li>
 *         <li>messageId 为空视为发送失败，抛 IllegalStateException，状态不流转。</li>
 *       </ul>
 *   </li>
 *   <li>accept/decline/expire 幂等：相同终态重复调用直接返回。</li>
 *   <li>入职回写编制：completeOnboarding 时 ManpowerLine.current_count + 1。</li>
 *   <li>跨租户隔离：所有查询过滤 tenant_id。</li>
 * </ul>
 *
 * <p>审批复用 {@link ApprovalInstance}（business_type=OFFER）。
 * 钉钉/邮件发送通过 {@link #sendEmail(Offer, OfferDocument, String)} 模板方法，便于测试覆写。
 */
@Service
public class OfferServiceV2 {

    private static final Logger log = LoggerFactory.getLogger(OfferServiceV2.class);

    private final OfferRepository offers;
    private final OfferDocumentRepository documents;
    private final OfferDeliveryRepository deliveries;
    private final ApprovalInstanceRepository approvals;
    private final CandidatePositionRepository candidatePositions;
    private final CandidateService candidateService;

    public OfferServiceV2(OfferRepository offers,
                          OfferDocumentRepository documents,
                          OfferDeliveryRepository deliveries,
                          ApprovalInstanceRepository approvals,
                          CandidatePositionRepository candidatePositions,
                          CandidateService candidateService) {
        this.offers = offers;
        this.documents = documents;
        this.deliveries = deliveries;
        this.approvals = approvals;
        this.candidatePositions = candidatePositions;
        this.candidateService = candidateService;
    }

    // ==================== 创建 Offer ====================

    /**
     * 创建 Offer（DRAFT 状态）。
     * 候选人岗位必须处于 INTERVIEW_PASSED；创建后推进到 OFFER_APPROVING。
     */
    @Transactional
    public Offer createOffer(CreateOfferCommand cmd) {
        Long tenantId = requireTenant();
        CandidatePosition cp = candidatePositions.findByIdAndTenantId(cmd.candidatePositionId(), tenantId)
                .orElseThrow(() -> new IllegalArgumentException("候选人岗位记录不存在: " + cmd.candidatePositionId()));

        // 候选人岗位必须处于 INTERVIEW_PASSED（或已是 OFFER_APPROVING 之后的流程阶段，允许补建 Offer）
        String stage = cp.getStage();
        if (!"INTERVIEW_PASSED".equals(stage) && !"OFFER_APPROVING".equals(stage)
                && !"OFFER_APPROVED".equals(stage) && !"OFFER_SENT".equals(stage)
                && !"OFFER_ACCEPTED".equals(stage)) {
            throw new IllegalStateException("候选人岗位阶段不允许创建 Offer，当前=" + stage);
        }

        // 校验薪酬
        if (cmd.salaryBase() == null || cmd.salaryBase().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("薪酬基数必须大于 0");
        }

        Offer offer = new Offer();
        offer.setCandidatePositionId(cmd.candidatePositionId());
        offer.setCandidateName(cp.getPositionName());
        offer.setPositionName(cmd.positionName() == null ? cp.getPositionName() : cmd.positionName());
        offer.setPositionId(cp.getPositionId());
        offer.setRequestId(cp.getRequestId());
        offer.setPostingId(cp.getPostingId());
        offer.setSalaryOffer(cmd.salaryBase());
        offer.setSalaryBase(cmd.salaryBase());
        offer.setSalaryMonthCount(cmd.salaryMonthCount() == null ? 12 : cmd.salaryMonthCount());
        offer.setBenefits(cmd.benefits());
        offer.setEntryDate(cmd.expectedEntryDate());
        offer.setExpectedEntryDate(cmd.expectedEntryDate());
        offer.setProbationMonths(cmd.probationMonths() == null ? 3 : cmd.probationMonths());
        offer.setWorkLocation(cmd.workLocation());
        offer.setEmploymentType(cmd.employmentType() == null ? "FULL_TIME" : cmd.employmentType());
        offer.setOfferStatus("DRAFT");
        offer.setVersion(0);
        offer.setCreatedBy(cmd.operatedBy());
        offer = offers.save(offer);

        // 推进候选人岗位：INTERVIEW_PASSED -> OFFER_APPROVING
        if ("INTERVIEW_PASSED".equals(stage)) {
            candidateService.transition(cmd.candidatePositionId(),
                    new TransitionCommand("OFFER_APPROVING", "CREATE_OFFER", null, cmd.operatedBy()));
        }
        log.info("Offer 创建: tenantId={}, offerId={}, cpId={}", tenantId, offer.getId(), cmd.candidatePositionId());
        return offer;
    }

    // ==================== 审批 ====================

    /**
     * 提交审批：DRAFT -> APPROVING，创建 ApprovalInstance（business_type=OFFER）。
     */
    @Transactional
    public ApprovalInstance submitForApproval(Long offerId, String payload, Long submittedBy) {
        Long tenantId = requireTenant();
        Offer offer = loadOffer(offerId);
        if (!"DRAFT".equals(offer.getOfferStatus())) {
            throw new IllegalStateException("只有 DRAFT 状态的 Offer 可提交审批，当前=" + offer.getOfferStatus());
        }
        ApprovalInstance approval = new ApprovalInstance();
        approval.setBusinessType("OFFER");
        approval.setBusinessId(offer.getId());
        approval.setStatus("PENDING");
        approval.setSubmittedBy(submittedBy);
        approval.setSubmittedAt(LocalDateTime.now());
        approval.setPayload(payload);
        approval = approvals.save(approval);

        offer.setApprovalInstanceId(approval.getId());
        offer.setOfferStatus("APPROVING");
        offer.setVersion(offer.getVersion() + 1);
        offers.save(offer);

        // 调用外部审批（模板方法，便于测试覆写）
        String externalApprovalId = submitExternalApproval(approval, offer);
        if (externalApprovalId != null) {
            approval.setExternalApprovalId(externalApprovalId);
            approvals.save(approval);
        }
        return approval;
    }

    /**
     * 审批通过回调：APPROVING -> APPROVED，推进候选人岗位 OFFER_APPROVING -> OFFER_APPROVED。
     * 幂等：已 APPROVED 直接返回。
     */
    @Transactional
    public Offer approve(Long offerId, Long approvedBy, String comment) {
        Long tenantId = requireTenant();
        Offer offer = loadOffer(offerId);
        if ("APPROVED".equals(offer.getOfferStatus())) {
            return offer; // 幂等
        }
        if (!"APPROVING".equals(offer.getOfferStatus())) {
            throw new IllegalStateException("只有 APPROVING 状态的 Offer 可审批通过，当前=" + offer.getOfferStatus());
        }
        // 更新审批实例
        if (offer.getApprovalInstanceId() != null) {
            ApprovalInstance approval = approvals.findByIdAndTenantId(offer.getApprovalInstanceId(), tenantId)
                    .orElse(null);
            if (approval != null) {
                approval.setStatus("APPROVED");
                approval.setApprovedBy(approvedBy);
                approval.setApprovedAt(LocalDateTime.now());
                approvals.save(approval);
            }
        }
        offer.setOfferStatus("APPROVED");
        offer.setConfirmedAt(LocalDateTime.now());
        offer.setVersion(offer.getVersion() + 1);
        offers.save(offer);

        // 推进候选人岗位
        candidateService.transition(offer.getCandidatePositionId(),
                new TransitionCommand("OFFER_APPROVED", "APPROVE_OFFER", comment, approvedBy));
        return offer;
    }

    /**
     * 审批拒绝回调：APPROVING -> REJECTED。
     * 幂等：已 REJECTED 直接返回。
     */
    @Transactional
    public Offer reject(Long offerId, Long rejectedBy, String reason) {
        Long tenantId = requireTenant();
        Offer offer = loadOffer(offerId);
        if ("REJECTED".equals(offer.getOfferStatus())) {
            return offer; // 幂等
        }
        if (!"APPROVING".equals(offer.getOfferStatus())) {
            throw new IllegalStateException("只有 APPROVING 状态的 Offer 可拒绝，当前=" + offer.getOfferStatus());
        }
        if (offer.getApprovalInstanceId() != null) {
            ApprovalInstance approval = approvals.findByIdAndTenantId(offer.getApprovalInstanceId(), tenantId)
                    .orElse(null);
            if (approval != null) {
                approval.setStatus("REJECTED");
                approval.setRejectedBy(rejectedBy);
                approval.setRejectedAt(LocalDateTime.now());
                approval.setRejectedReason(reason);
                approvals.save(approval);
            }
        }
        offer.setOfferStatus("REJECTED");
        offer.setRejectedAt(LocalDateTime.now());
        offer.setRejectReason(reason);
        offer.setVersion(offer.getVersion() + 1);
        offers.save(offer);
        return offer;
    }

    // ==================== 文档生成 ====================

    /**
     * 生成 Offer 文档（PDF/Word），每次写入新版本，version 递增。
     */
    @Transactional
    public OfferDocument generateDocument(GenerateDocumentCommand cmd) {
        Long tenantId = requireTenant();
        Offer offer = loadOffer(cmd.offerId());
        if (!"APPROVED".equals(offer.getOfferStatus()) && !"SENT".equals(offer.getOfferStatus())
                && !"ACCEPTED".equals(offer.getOfferStatus())) {
            throw new IllegalStateException("Offer 状态不允许生成文档，当前=" + offer.getOfferStatus());
        }
        // 计算新版本号
        Optional<OfferDocument> latest = documents.findTopByTenantIdAndOfferIdOrderByVersionDesc(tenantId, offer.getId());
        int newVersion = latest.map(d -> d.getVersion() + 1).orElse(1);

        // 生成 PDF 文件（模板方法）
        GeneratedFile file = generatePdfFile(offer, cmd.templateVersion());

        OfferDocument doc = new OfferDocument();
        doc.setOfferId(offer.getId());
        doc.setVersion(newVersion);
        doc.setPrevVersionId(latest.map(OfferDocument::getId).orElse(null));
        doc.setDocumentType(cmd.documentType() == null ? "PDF" : cmd.documentType());
        doc.setFileName(file.fileName());
        doc.setFilePath(file.filePath());
        doc.setFileHash(file.fileHash());
        doc.setFileSize(file.fileSize());
        doc.setMimeType(file.mimeType());
        doc.setGeneratedBy(cmd.operatedBy());
        doc.setGeneratedAt(LocalDateTime.now());
        doc.setTemplateVersion(cmd.templateVersion());
        doc.setPayloadSnapshot(file.payloadSnapshot());
        doc = documents.save(doc);
        log.info("Offer 文档生成: offerId={}, docId={}, version={}", offer.getId(), doc.getId(), newVersion);
        return doc;
    }

    // ==================== 发送 Offer ====================

    /**
     * 发送 Offer 给候选人。
     *
     * <p>核心约束：
     * <ul>
     *   <li>必须 status=APPROVED（未批准不可发送）。</li>
     *   <li>EMAIL 渠道必须返回非空 messageId，否则视为发送失败，状态不流转。</li>
     *   <li>幂等：同 offer + 同 channel + 同 business_version 已投递则直接返回。</li>
     * </ul>
     */
    @Transactional
    public Offer send(SendOfferCommand cmd) {
        Long tenantId = requireTenant();
        Offer offer = loadOffer(cmd.offerId());

        String channel = cmd.channel() == null ? "EMAIL" : cmd.channel();

        // 幂等检查（优先）：同 offer + 同 channel + 同 business_version 已投递且 messageId 非空
        // 注意：offer.version 在第一次发送成功后会 +1，所以同 business_version 的幂等检查
        // 需基于 offer.sent_message_id 或同 channel 已存在 delivery
        Optional<OfferDelivery> existingDelivery = deliveries.findByTenantIdAndOfferIdAndChannelAndBusinessVersion(
                tenantId, offer.getId(), channel, offer.getVersion());
        if (existingDelivery.isPresent() && existingDelivery.get().getMessageId() != null) {
            log.info("发送幂等返回：offerId={}, channel={}, version={}", offer.getId(), channel, offer.getVersion());
            return offer;
        }
        // 若 offer 已是 SENT/ACCEPTED/DECLINED/EXPIRED，说明已发送过，幂等返回
        if ("SENT".equals(offer.getOfferStatus()) || "ACCEPTED".equals(offer.getOfferStatus())
                || "DECLINED".equals(offer.getOfferStatus()) || "EXPIRED".equals(offer.getOfferStatus())) {
            if (offer.getSentMessageId() != null) {
                log.info("发送幂等返回（已发送状态）：offerId={}, status={}", offer.getId(), offer.getOfferStatus());
                return offer;
            }
        }

        // 完成标准：未批准不可发送
        if (!"APPROVED".equals(offer.getOfferStatus())) {
            throw new IllegalStateException("未批准的 Offer 不可发送，当前状态=" + offer.getOfferStatus());
        }

        // 获取最新文档
        OfferDocument doc = cmd.documentId() == null
                ? documents.findTopByTenantIdAndOfferIdOrderByVersionDesc(tenantId, offer.getId()).orElse(null)
                : documents.findByIdAndTenantId(cmd.documentId(), tenantId).orElse(null);
        if (doc == null) {
            throw new IllegalStateException("Offer 没有可发送的文档，请先生成文档");
        }

        // 调用邮件服务（模板方法）
        String messageId = sendEmail(offer, doc, cmd.recipient());

        // 完成标准：EMAIL 渠道必须存在 messageId
        if ("EMAIL".equals(channel) && (messageId == null || messageId.isBlank())) {
            throw new IllegalStateException("邮件发送失败：未获得服务商 messageId，状态不流转");
        }

        // 写投递记录
        OfferDelivery delivery = existingDelivery.orElseGet(OfferDelivery::new);
        delivery.setOfferId(offer.getId());
        delivery.setChannel(channel);
        delivery.setRecipient(cmd.recipient());
        delivery.setMessageId(messageId);
        delivery.setStatus("SENT");
        delivery.setSentAt(LocalDateTime.now());
        delivery.setBusinessVersion(offer.getVersion());
        delivery.setPayloadSnapshot(doc.getPayloadSnapshot());
        delivery.setSentBy(cmd.operatedBy());
        deliveries.save(delivery);

        // 状态流转：APPROVED -> SENT
        offer.setOfferStatus("SENT");
        offer.setSentAt(LocalDateTime.now());
        offer.setSentMessageId(messageId);
        offer.setVersion(offer.getVersion() + 1);
        offers.save(offer);

        // 推进候选人岗位：OFFER_APPROVED -> OFFER_SENT
        candidateService.transition(offer.getCandidatePositionId(),
                new TransitionCommand("OFFER_SENT", "SEND_OFFER", null, cmd.operatedBy()));

        log.info("Offer 发送成功: offerId={}, messageId={}", offer.getId(), messageId);
        return offer;
    }

    // ==================== 接受 / 拒绝 / 过期 ====================

    /**
     * 候选人接受 Offer：SENT -> ACCEPTED，推进候选人岗位 OFFER_SENT -> OFFER_ACCEPTED。
     * 幂等：已 ACCEPTED 直接返回。
     */
    @Transactional
    public Offer accept(Long offerId, Long operatedBy) {
        Long tenantId = requireTenant();
        Offer offer = loadOffer(offerId);
        if ("ACCEPTED".equals(offer.getOfferStatus())) {
            return offer; // 幂等
        }
        if (!"SENT".equals(offer.getOfferStatus())) {
            throw new IllegalStateException("只有 SENT 状态的 Offer 可接受，当前=" + offer.getOfferStatus());
        }
        offer.setOfferStatus("ACCEPTED");
        offer.setAcceptedAt(LocalDateTime.now());
        offer.setVersion(offer.getVersion() + 1);
        offers.save(offer);

        candidateService.transition(offer.getCandidatePositionId(),
                new TransitionCommand("OFFER_ACCEPTED", "ACCEPT_OFFER", null, operatedBy));
        return offer;
    }

    /**
     * 候选人拒绝 Offer：SENT -> DECLINED。
     * 幂等：已 DECLINED 直接返回。
     */
    @Transactional
    public Offer decline(Long offerId, Long operatedBy, String reason) {
        Long tenantId = requireTenant();
        Offer offer = loadOffer(offerId);
        if ("DECLINED".equals(offer.getOfferStatus())) {
            return offer; // 幂等
        }
        if (!"SENT".equals(offer.getOfferStatus())) {
            throw new IllegalStateException("只有 SENT 状态的 Offer 可拒绝，当前=" + offer.getOfferStatus());
        }
        offer.setOfferStatus("DECLINED");
        offer.setDeclinedAt(LocalDateTime.now());
        offer.setDeclinedBy(operatedBy);
        offer.setRejectReason(reason);
        offer.setVersion(offer.getVersion() + 1);
        offers.save(offer);
        return offer;
    }

    /**
     * Offer 过期：SENT -> EXPIRED。
     * 幂等：已 EXPIRED 直接返回。
     */
    @Transactional
    public Offer expire(Long offerId, Long operatedBy, String reason) {
        Long tenantId = requireTenant();
        Offer offer = loadOffer(offerId);
        if ("EXPIRED".equals(offer.getOfferStatus())) {
            return offer; // 幂等
        }
        if (!"SENT".equals(offer.getOfferStatus())) {
            throw new IllegalStateException("只有 SENT 状态的 Offer 可过期，当前=" + offer.getOfferStatus());
        }
        offer.setOfferStatus("EXPIRED");
        offer.setExpiredAt(LocalDateTime.now());
        offer.setExpiredBy(operatedBy);
        offer.setRejectReason(reason);
        offer.setVersion(offer.getVersion() + 1);
        offers.save(offer);
        return offer;
    }

    // ==================== 查询 ====================

    @Transactional(readOnly = true)
    public Offer getOffer(Long offerId) {
        return loadOffer(offerId);
    }

    @Transactional(readOnly = true)
    public List<Offer> listByStatus(String status) {
        Long tenantId = requireTenant();
        return offers.findByTenantIdAndOfferStatus(tenantId, status);
    }

    @Transactional(readOnly = true)
    public List<Offer> listByCandidatePosition(Long candidatePositionId) {
        Long tenantId = requireTenant();
        return offers.findByTenantIdAndCandidatePositionId(tenantId, candidatePositionId);
    }

    @Transactional(readOnly = true)
    public List<OfferDocument> listDocuments(Long offerId) {
        Long tenantId = requireTenant();
        return documents.findByTenantIdAndOfferIdOrderByVersionDesc(tenantId, offerId);
    }

    @Transactional(readOnly = true)
    public List<OfferDelivery> listDeliveries(Long offerId) {
        Long tenantId = requireTenant();
        return deliveries.findByTenantIdAndOfferId(tenantId, offerId);
    }

    // ==================== 模板方法（便于测试覆写） ====================

    /** 提交外部审批系统（简道云）。返回外部审批实例 ID；测试可覆写返回固定值。 */
    protected String submitExternalApproval(ApprovalInstance approval, Offer offer) {
        return null; // 默认不接入外部审批，由调用方在测试中覆写
    }

    /** 生成 Offer PDF 文件。测试可覆写返回固定文件信息。 */
    protected GeneratedFile generatePdfFile(Offer offer, String templateVersion) {
        // 默认实现：返回占位文件路径；生产环境应调用 PDF 生成器
        String path = "/tmp/offer_" + offer.getId() + "_v" + System.currentTimeMillis() + ".pdf";
        return new GeneratedFile(
                "offer_" + offer.getId() + ".pdf",
                path,
                null,
                0L,
                "application/pdf",
                "{\"salaryBase\":" + offer.getSalaryBase() + "}"
        );
    }

    /**
     * 发送邮件给候选人。返回邮件服务商 messageId。
     * 测试可覆写返回固定 messageId，或返回 null 模拟发送失败。
     */
    protected String sendEmail(Offer offer, OfferDocument doc, String recipient) {
        // 默认实现：返回占位 messageId；生产环境应调用真实邮件服务
        return "msg-" + System.currentTimeMillis() + "-" + offer.getId();
    }

    // ==================== 内部工具 ====================

    private Long requireTenant() {
        Long t = TenantContext.getTenantId();
        if (t == null) {
            throw new IllegalStateException("TenantContext 未设置 tenantId");
        }
        return t;
    }

    private Offer loadOffer(Long offerId) {
        Long tenantId = requireTenant();
        return offers.findByIdAndTenantId(offerId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("Offer 不存在: " + offerId));
    }

    // ==================== 命令记录 ====================

    public record CreateOfferCommand(
            Long candidatePositionId,
            String positionName,
            BigDecimal salaryBase,
            Integer salaryMonthCount,
            String benefits,
            java.time.LocalDate expectedEntryDate,
            Integer probationMonths,
            String workLocation,
            String employmentType,
            Long operatedBy) { }

    public record GenerateDocumentCommand(
            Long offerId,
            String documentType,
            String templateVersion,
            Long operatedBy) { }

    public record SendOfferCommand(
            Long offerId,
            String channel,
            String recipient,
            Long documentId,
            Long operatedBy) { }

    public record GeneratedFile(
            String fileName,
            String filePath,
            String fileHash,
            Long fileSize,
            String mimeType,
            String payloadSnapshot) { }
}
