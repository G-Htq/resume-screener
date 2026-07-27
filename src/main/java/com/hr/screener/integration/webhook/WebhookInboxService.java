package com.hr.screener.integration.webhook;

import com.hr.screener.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Webhook Inbox 服务 — 实现文档第 9 节原则 5：
 * "外部回调先验签和入 Inbox，再异步执行业务"。
 *
 * <p>核心职责：
 * <ul>
 *   <li>{@link #ingest}：验签后将事件落库，立即返回。同一 (source, externalEventId)
 *       重复推送时返回已有记录，保证幂等。</li>
 *   <li>{@link #markProcessing}：异步消费前抢占状态，避免并发处理同一事件。</li>
 *   <li>{@link #markSuccess}：处理成功后置 SUCCESS。</li>
 *   <li>{@link #markFailed}：处理失败后递增 attemptCount；超阈值置 DEAD。</li>
 *   <li>{@link #fetchPending}：异步消费者轮询拉取待处理事件。</li>
 * </ul>
 *
 * <p>所有写操作均使用 {@link Transactional#propagation()} = REQUIRES_NEW 的独立事务，
 * 避免业务事务回滚连带 Inbox 状态丢失。
 */
@Slf4j
@Service
public class WebhookInboxService {

    private final WebhookInboxRepository inboxRepository;

    public WebhookInboxService(WebhookInboxRepository inboxRepository) {
        this.inboxRepository = inboxRepository;
    }

    /**
     * 落库事件。幂等：同一 (tenantId, source, externalEventId) 重复推送返回已有记录。
     *
     * @param source           来源（JDY/DINGTALK/OTHER）
     * @param externalEventId  外部事件 ID
     * @param eventType        事件类型
     * @param payload          原始 body（验签后）
     * @param signature        已验签的签名值
     * @return 落库或已存在的 WebhookInbox
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public WebhookInbox ingest(String source, String externalEventId, String eventType,
                                String payload, String signature) {
        Long tenantId = TenantContext.getTenantId();

        Optional<WebhookInbox> existing = inboxRepository
                .findByTenantIdAndSourceAndExternalEventId(tenantId, source, externalEventId);
        if (existing.isPresent()) {
            log.info("Webhook Inbox 命中幂等记录: tenantId={}, source={}, externalEventId={}, id={}, status={}",
                    tenantId, source, externalEventId, existing.get().getId(), existing.get().getStatus());
            return existing.get();
        }

        WebhookInbox inbox = new WebhookInbox();
        inbox.setSource(source);
        inbox.setExternalEventId(externalEventId);
        inbox.setEventType(eventType);
        inbox.setPayload(payload);
        inbox.setSignature(signature);
        inbox.setStatus("PENDING");
        inbox.setAttemptCount(0);
        inbox.setMaxAttempts(5);
        try {
            WebhookInbox saved = inboxRepository.save(inbox);
            log.info("Webhook Inbox 落库: tenantId={}, source={}, externalEventId={}, id={}",
                    tenantId, source, externalEventId, saved.getId());
            return saved;
        } catch (DataIntegrityViolationException e) {
            // 并发情况下唯一约束兜底，再次查询返回已有记录
            return inboxRepository
                    .findByTenantIdAndSourceAndExternalEventId(tenantId, source, externalEventId)
                    .orElseThrow(() -> e);
        }
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void markProcessing(Long inboxId) {
        WebhookInbox inbox = inboxRepository.findById(inboxId).orElse(null);
        if (inbox == null) return;
        inbox.setStatus("PROCESSING");
        inbox.setAttemptCount(inbox.getAttemptCount() + 1);
        inbox.setLastAttemptAt(LocalDateTime.now());
        inbox.setTraceId(MDC.get("traceId"));
        inboxRepository.save(inbox);
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void markSuccess(Long inboxId) {
        WebhookInbox inbox = inboxRepository.findById(inboxId).orElse(null);
        if (inbox == null) return;
        inbox.setStatus("SUCCESS");
        inbox.setProcessedAt(LocalDateTime.now());
        inboxRepository.save(inbox);
        log.info("Webhook Inbox 处理成功: id={}, source={}, externalEventId={}",
                inbox.getId(), inbox.getSource(), inbox.getExternalEventId());
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void markFailed(Long inboxId, String errorMessage) {
        WebhookInbox inbox = inboxRepository.findById(inboxId).orElse(null);
        if (inbox == null) return;
        inbox.setStatus(inbox.getAttemptCount() >= inbox.getMaxAttempts() ? "DEAD" : "FAILED");
        inbox.setLastError(truncate(errorMessage, 1000));
        inbox.setLastAttemptAt(LocalDateTime.now());
        inboxRepository.save(inbox);
        if ("DEAD".equals(inbox.getStatus())) {
            log.error("Webhook Inbox 进入死信: id={}, source={}, externalEventId={}, attempts={}, error={}",
                    inbox.getId(), inbox.getSource(), inbox.getExternalEventId(),
                    inbox.getAttemptCount(), errorMessage);
        } else {
            log.warn("Webhook Inbox 处理失败: id={}, source={}, attempts={}, error={}",
                    inbox.getId(), inbox.getSource(), inbox.getAttemptCount(), errorMessage);
        }
    }

    /**
     * 异步消费者调用：取一批 PENDING 事件进行处理。
     * 注意：调用方需自行调用 {@link #markProcessing} 抢占，避免重复处理。
     */
    public List<WebhookInbox> fetchPending(int limit) {
        return inboxRepository.findPendingBatch(limit);
    }

    /**
     * 取可重试的 FAILED 事件。
     */
    public List<WebhookInbox> fetchRetryable(int limit) {
        return inboxRepository.findRetryableBatch(limit);
    }

    private String truncate(String s, int maxLen) {
        if (s == null) return null;
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }
}
