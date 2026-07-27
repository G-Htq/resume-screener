package com.hr.screener.offer;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Offer 投递记录。
 *
 * <p>每次投递一行：EMAIL/DINGTALK/HANDOVER。
 * EMAIL 渠道必须填写 message_id（服务商消息回执），否则视为未真正发送。
 *
 * <p>幂等键：(tenant_id, offer_id, channel, business_version) — 同一 Offer 同一版本同一渠道只投递一次。
 */
@Entity
@Table(name = "hr_offer_delivery")
public class OfferDelivery extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "offer_id", nullable = false)
    private Long offerId;

    /** EMAIL/DINGTALK/HANDOVER */
    @Column(nullable = false, length = 20)
    private String channel;

    /** 收件人邮箱/钉钉 userId */
    @Column(length = 500)
    private String recipient;

    /** 服务商消息 ID（EMAIL 必填，发送成功的回执） */
    @Column(name = "message_id", length = 200)
    private String messageId;

    @Column(name = "external_delivery_id", length = 100)
    private String externalDeliveryId;

    /** SENT/DELIVERED/FAILED/BOUNCED */
    @Column(nullable = false, length = 20)
    private String status = "SENT";

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    @Column(name = "delivered_at")
    private LocalDateTime deliveredAt;

    @Column(name = "failed_reason", length = 500)
    private String failedReason;

    /** 对应 offer.version，用于幂等键 */
    @Column(name = "business_version", nullable = false)
    private Integer businessVersion = 0;

    @Column(name = "payload_snapshot", columnDefinition = "TEXT")
    private String payloadSnapshot;

    @Column(name = "sent_by")
    private Long sentBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
        if (this.sentAt == null) this.sentAt = this.createdAt;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getOfferId() { return offerId; }
    public void setOfferId(Long offerId) { this.offerId = offerId; }
    public String getChannel() { return channel; }
    public void setChannel(String channel) { this.channel = channel; }
    public String getRecipient() { return recipient; }
    public void setRecipient(String recipient) { this.recipient = recipient; }
    public String getMessageId() { return messageId; }
    public void setMessageId(String messageId) { this.messageId = messageId; }
    public String getExternalDeliveryId() { return externalDeliveryId; }
    public void setExternalDeliveryId(String externalDeliveryId) { this.externalDeliveryId = externalDeliveryId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDateTime getSentAt() { return sentAt; }
    public void setSentAt(LocalDateTime sentAt) { this.sentAt = sentAt; }
    public LocalDateTime getDeliveredAt() { return deliveredAt; }
    public void setDeliveredAt(LocalDateTime deliveredAt) { this.deliveredAt = deliveredAt; }
    public String getFailedReason() { return failedReason; }
    public void setFailedReason(String failedReason) { this.failedReason = failedReason; }
    public Integer getBusinessVersion() { return businessVersion; }
    public void setBusinessVersion(Integer businessVersion) { this.businessVersion = businessVersion; }
    public String getPayloadSnapshot() { return payloadSnapshot; }
    public void setPayloadSnapshot(String payloadSnapshot) { this.payloadSnapshot = payloadSnapshot; }
    public Long getSentBy() { return sentBy; }
    public void setSentBy(Long sentBy) { this.sentBy = sentBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
