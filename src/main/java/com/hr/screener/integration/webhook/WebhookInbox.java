package com.hr.screener.integration.webhook;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Webhook Inbox 实体 — 实现文档第 9 节原则 5：
 * "外部回调先验签和入 Inbox，再异步执行业务"。
 *
 * <p>状态机：
 * <pre>
 * PENDING -> PROCESSING -> SUCCESS
 *                    |
 *                    +-> FAILED -> (重试) PROCESSING
 *                              |
 *                              +-> DEAD（超过 max_attempts）
 * </pre>
 *
 * <p>幂等性：通过 (source, externalEventId) 唯一约束保证同一外部事件不重复入库。
 * 重复推送时数据库抛唯一约束冲突，Inbox 返回已有记录，业务侧幂等。
 */
@Entity
@Table(name = "webhook_inbox",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_webhook_inbox_source_event",
                columnNames = {"source", "external_event_id"}))
public class WebhookInbox extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** JDY / DINGTALK / OTHER */
    @Column(nullable = false, length = 32)
    private String source;

    /** 外部事件唯一 ID（简道云 data_id / 钉钉 msg_id） */
    @Column(name = "external_event_id", nullable = false, length = 128)
    private String externalEventId;

    /** add_data / update_data / employee_change 等 */
    @Column(name = "event_type", length = 64)
    private String eventType;

    /** 原始 webhook body（验签后） */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String payload;

    /** 已验签的签名值，用于审计追溯 */
    @Column(length = 256)
    private String signature;

    /** PENDING / PROCESSING / SUCCESS / FAILED / DEAD */
    @Column(nullable = false, length = 16)
    private String status = "PENDING";

    @Column(name = "attempt_count", nullable = false)
    private Integer attemptCount = 0;

    @Column(name = "max_attempts", nullable = false)
    private Integer maxAttempts = 5;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "last_attempt_at")
    private LocalDateTime lastAttemptAt;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    @Column(name = "trace_id", length = 64)
    private String traceId;

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getExternalEventId() { return externalEventId; }
    public void setExternalEventId(String externalEventId) { this.externalEventId = externalEventId; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public String getPayload() { return payload; }
    public void setPayload(String payload) { this.payload = payload; }
    public String getSignature() { return signature; }
    public void setSignature(String signature) { this.signature = signature; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Integer getAttemptCount() { return attemptCount; }
    public void setAttemptCount(Integer attemptCount) { this.attemptCount = attemptCount; }
    public Integer getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(Integer maxAttempts) { this.maxAttempts = maxAttempts; }
    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }
    public LocalDateTime getLastAttemptAt() { return lastAttemptAt; }
    public void setLastAttemptAt(LocalDateTime lastAttemptAt) { this.lastAttemptAt = lastAttemptAt; }
    public LocalDateTime getProcessedAt() { return processedAt; }
    public void setProcessedAt(LocalDateTime processedAt) { this.processedAt = processedAt; }
    public String getTraceId() { return traceId; }
    public void setTraceId(String traceId) { this.traceId = traceId; }
}
