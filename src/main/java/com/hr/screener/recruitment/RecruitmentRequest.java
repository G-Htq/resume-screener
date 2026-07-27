package com.hr.screener.recruitment;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 招聘需求实体 — 部门发起的招聘申请。
 *
 * <p>状态机：
 * <pre>
 * DRAFT -> SUBMITTED -> APPROVING -> APPROVED -> CONVERTED/CLOSED
 *               |                          |
 *               +-> REJECTED               +-> CANCELLED
 * </pre>
 *
 * <p>超编判断：headcount > 部门缺口（hr_manpower_line.gap_count 之和）时 over_quota=true。
 * 超编需求仍可提交审批，但需更高级别审批人确认。
 */
@Entity
@Table(name = "hr_recruitment_request",
        uniqueConstraints = @UniqueConstraint(
                name = "hr_recruitment_request_tenant_code_key",
                columnNames = {"tenant_id", "request_code"}))
public class RecruitmentRequest extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "request_code", nullable = false, length = 50)
    private String requestCode;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(name = "department_id", nullable = false)
    private Long departmentId;

    @Column(name = "position_id")
    private Long positionId;

    @Column(name = "position_name", nullable = false, length = 100)
    private String positionName;

    @Column(name = "manpower_plan_id")
    private Long manpowerPlanId;

    @Column(name = "manpower_line_id")
    private Long manpowerLineId;

    /** FULL_TIME/PART_TIME/CONTRACT/INTERN */
    @Column(name = "employment_type", length = 20)
    private String employmentType = "FULL_TIME";

    @Column(nullable = false)
    private Integer headcount = 1;

    /** HIGH/NORMAL/LOW */
    @Column(length = 20)
    private String urgency = "NORMAL";

    @Column(name = "expected_date")
    private LocalDate expectedDate;

    @Column(name = "job_description", columnDefinition = "TEXT")
    private String jobDescription;

    @Column(columnDefinition = "TEXT")
    private String requirements;

    @Column(name = "salary_min", precision = 10, scale = 2)
    private BigDecimal salaryMin;

    @Column(name = "salary_max", precision = 10, scale = 2)
    private BigDecimal salaryMax;

    @Column(name = "over_quota", nullable = false)
    private Boolean overQuota = false;

    @Column(name = "over_quota_reason", length = 500)
    private String overQuotaReason;

    /** DRAFT/SUBMITTED/APPROVING/APPROVED/REJECTED/CONVERTED/CANCELLED/CLOSED */
    @Column(nullable = false, length = 20)
    private String status = "DRAFT";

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

    @Column(name = "cancelled_by")
    private Long cancelledBy;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Column(name = "approval_instance_id")
    private Long approvalInstanceId;

    @Column(name = "converted_plan_id")
    private Long convertedPlanId;

    @Column(nullable = false)
    private Integer version = 0;

    @Column(name = "lifecycle_status", nullable = false, length = 20)
    private String lifecycleStatus = "ACTIVE";

    @Column(name = "created_by")
    private Long createdBy;

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getRequestCode() { return requestCode; }
    public void setRequestCode(String requestCode) { this.requestCode = requestCode; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public Long getDepartmentId() { return departmentId; }
    public void setDepartmentId(Long departmentId) { this.departmentId = departmentId; }
    public Long getPositionId() { return positionId; }
    public void setPositionId(Long positionId) { this.positionId = positionId; }
    public String getPositionName() { return positionName; }
    public void setPositionName(String positionName) { this.positionName = positionName; }
    public Long getManpowerPlanId() { return manpowerPlanId; }
    public void setManpowerPlanId(Long manpowerPlanId) { this.manpowerPlanId = manpowerPlanId; }
    public Long getManpowerLineId() { return manpowerLineId; }
    public void setManpowerLineId(Long manpowerLineId) { this.manpowerLineId = manpowerLineId; }
    public String getEmploymentType() { return employmentType; }
    public void setEmploymentType(String employmentType) { this.employmentType = employmentType; }
    public Integer getHeadcount() { return headcount; }
    public void setHeadcount(Integer headcount) { this.headcount = headcount; }
    public String getUrgency() { return urgency; }
    public void setUrgency(String urgency) { this.urgency = urgency; }
    public LocalDate getExpectedDate() { return expectedDate; }
    public void setExpectedDate(LocalDate expectedDate) { this.expectedDate = expectedDate; }
    public String getJobDescription() { return jobDescription; }
    public void setJobDescription(String jobDescription) { this.jobDescription = jobDescription; }
    public String getRequirements() { return requirements; }
    public void setRequirements(String requirements) { this.requirements = requirements; }
    public BigDecimal getSalaryMin() { return salaryMin; }
    public void setSalaryMin(BigDecimal salaryMin) { this.salaryMin = salaryMin; }
    public BigDecimal getSalaryMax() { return salaryMax; }
    public void setSalaryMax(BigDecimal salaryMax) { this.salaryMax = salaryMax; }
    public Boolean getOverQuota() { return overQuota; }
    public void setOverQuota(Boolean overQuota) { this.overQuota = overQuota; }
    public String getOverQuotaReason() { return overQuotaReason; }
    public void setOverQuotaReason(String overQuotaReason) { this.overQuotaReason = overQuotaReason; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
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
    public Long getCancelledBy() { return cancelledBy; }
    public void setCancelledBy(Long cancelledBy) { this.cancelledBy = cancelledBy; }
    public LocalDateTime getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(LocalDateTime cancelledAt) { this.cancelledAt = cancelledAt; }
    public LocalDateTime getClosedAt() { return closedAt; }
    public void setClosedAt(LocalDateTime closedAt) { this.closedAt = closedAt; }
    public Long getApprovalInstanceId() { return approvalInstanceId; }
    public void setApprovalInstanceId(Long approvalInstanceId) { this.approvalInstanceId = approvalInstanceId; }
    public Long getConvertedPlanId() { return convertedPlanId; }
    public void setConvertedPlanId(Long convertedPlanId) { this.convertedPlanId = convertedPlanId; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }
    public Long getCreatedBy() { return createdBy; }
    public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }
}
