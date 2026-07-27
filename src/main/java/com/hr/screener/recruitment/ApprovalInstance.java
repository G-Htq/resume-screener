package com.hr.screener.recruitment;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 审批实例 — 关联简道云审批流程。
 *
 * <p>简道云审批流通过 webhook 推送状态变更，本表持久化审批实例。
 * 一个业务实体可关联多个审批实例（重新提交时生成新实例），但同一时刻只有一个生效。
 *
 * <p>状态：PENDING -> APPROVED/REJECTED/CANCELLED
 */
@Entity
@Table(name = "hr_approval_instance")
public class ApprovalInstance extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** RECRUITMENT_REQUEST/PLAN_CHANGE/OFFER 等 */
    @Column(name = "business_type", nullable = false, length = 30)
    private String businessType;

    @Column(name = "business_id", nullable = false)
    private Long businessId;

    @Column(name = "approval_code", length = 100)
    private String approvalCode;

    /** 简道云审批实例 ID */
    @Column(name = "external_approval_id", length = 100)
    private String externalApprovalId;

    /** PENDING/APPROVED/REJECTED/CANCELLED */
    @Column(nullable = false, length = 20)
    private String status = "PENDING";

    @Column(name = "current_step", length = 100)
    private String currentStep;

    @Column(name = "submitted_by")
    private Long submittedBy;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    @Column(name = "approved_by")
    private Long approvedBy;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "rejected_by")
    private Long rejectedBy;

    @Column(name = "rejected_at")
    private LocalDateTime rejectedAt;

    @Column(name = "rejected_reason", length = 500)
    private String rejectedReason;

    /** 提交给简道云的表单数据 JSON 快照 */
    @Column(columnDefinition = "TEXT")
    private String payload;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getBusinessType() { return businessType; }
    public void setBusinessType(String businessType) { this.businessType = businessType; }
    public Long getBusinessId() { return businessId; }
    public void setBusinessId(Long businessId) { this.businessId = businessId; }
    public String getApprovalCode() { return approvalCode; }
    public void setApprovalCode(String approvalCode) { this.approvalCode = approvalCode; }
    public String getExternalApprovalId() { return externalApprovalId; }
    public void setExternalApprovalId(String externalApprovalId) { this.externalApprovalId = externalApprovalId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getCurrentStep() { return currentStep; }
    public void setCurrentStep(String currentStep) { this.currentStep = currentStep; }
    public Long getSubmittedBy() { return submittedBy; }
    public void setSubmittedBy(Long submittedBy) { this.submittedBy = submittedBy; }
    public LocalDateTime getSubmittedAt() { return submittedAt; }
    public void setSubmittedAt(LocalDateTime submittedAt) { this.submittedAt = submittedAt; }
    public Long getApprovedBy() { return approvedBy; }
    public void setApprovedBy(Long approvedBy) { this.approvedBy = approvedBy; }
    public LocalDateTime getApprovedAt() { return approvedAt; }
    public void setApprovedAt(LocalDateTime approvedAt) { this.approvedAt = approvedAt; }
    public Long getRejectedBy() { return rejectedBy; }
    public void setRejectedBy(Long rejectedBy) { this.rejectedBy = rejectedBy; }
    public LocalDateTime getRejectedAt() { return rejectedAt; }
    public void setRejectedAt(LocalDateTime rejectedAt) { this.rejectedAt = rejectedAt; }
    public String getRejectedReason() { return rejectedReason; }
    public void setRejectedReason(String rejectedReason) { this.rejectedReason = rejectedReason; }
    public String getPayload() { return payload; }
    public void setPayload(String payload) { this.payload = payload; }
}
