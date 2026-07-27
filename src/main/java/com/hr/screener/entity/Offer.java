package com.hr.screener.entity;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Offer实体
 */
@Entity
@Table(name = "hr_offer")
public class Offer extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "interview_id")
    private Interview interview;

    @Column(nullable = false, length = 100)
    private String candidateName;

    @Column(nullable = false, length = 100)
    private String positionName;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "department_id")
    private Department department;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal salaryOffer;

    @Column(columnDefinition = "TEXT")
    private String benefits;

    private LocalDate entryDate;

    @Column(length = 20)
    private String offerStatus = "PENDING";

    private LocalDateTime sentAt;

    private LocalDateTime confirmedAt;

    private LocalDateTime rejectedAt;

    @Column(length = 500)
    private String rejectReason;

    private Long createdBy;

    // ===== V17 扩展字段 =====
    /** 关联候选人岗位投递记录（V14 引入） */
    @Column(name = "candidate_position_id")
    private Long candidatePositionId;

    @Column(name = "request_id")
    private Long requestId;

    @Column(name = "posting_id")
    private Long postingId;

    @Column(name = "position_id")
    private Long positionId;

    /** FULL_TIME/PART_TIME/CONTRACT/INTERN */
    @Column(name = "employment_type", length = 20)
    private String employmentType = "FULL_TIME";

    /** 薪酬基数（年化/月化由 salary_month_count 决定） */
    @Column(name = "salary_base", precision = 12, scale = 2)
    private BigDecimal salaryBase;

    /** 薪酬月数（13/14/15 等） */
    @Column(name = "salary_month_count")
    private Integer salaryMonthCount;

    @Column(name = "expected_entry_date")
    private LocalDate expectedEntryDate;

    @Column(name = "probation_months")
    private Integer probationMonths;

    @Column(name = "work_location", length = 200)
    private String workLocation;

    /** 关联审批实例 ID */
    @Column(name = "approval_instance_id")
    private Long approvalInstanceId;

    @Column(nullable = false)
    private Integer version = 0;

    @Column(name = "lifecycle_status", nullable = false, length = 20)
    private String lifecycleStatus = "ACTIVE";

    /** 邮件服务商返回的消息 ID（发送成功后写入） */
    @Column(name = "sent_message_id", length = 200)
    private String sentMessageId;

    @Column(name = "expired_at")
    private LocalDateTime expiredAt;

    @Column(name = "expired_by")
    private Long expiredBy;

    @Column(name = "accepted_at")
    private LocalDateTime acceptedAt;

    @Column(name = "declined_at")
    private LocalDateTime declinedAt;

    @Column(name = "declined_by")
    private Long declinedBy;

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Interview getInterview() { return interview; }
    public void setInterview(Interview interview) { this.interview = interview; }
    public String getCandidateName() { return candidateName; }
    public void setCandidateName(String candidateName) { this.candidateName = candidateName; }
    public String getPositionName() { return positionName; }
    public void setPositionName(String positionName) { this.positionName = positionName; }
    public Department getDepartment() { return department; }
    public void setDepartment(Department department) { this.department = department; }
    public BigDecimal getSalaryOffer() { return salaryOffer; }
    public void setSalaryOffer(BigDecimal salaryOffer) { this.salaryOffer = salaryOffer; }
    public String getBenefits() { return benefits; }
    public void setBenefits(String benefits) { this.benefits = benefits; }
    public LocalDate getEntryDate() { return entryDate; }
    public void setEntryDate(LocalDate entryDate) { this.entryDate = entryDate; }
    public String getOfferStatus() { return offerStatus; }
    public void setOfferStatus(String offerStatus) { this.offerStatus = offerStatus; }
    public LocalDateTime getSentAt() { return sentAt; }
    public void setSentAt(LocalDateTime sentAt) { this.sentAt = sentAt; }
    public LocalDateTime getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(LocalDateTime confirmedAt) { this.confirmedAt = confirmedAt; }
    public LocalDateTime getRejectedAt() { return rejectedAt; }
    public void setRejectedAt(LocalDateTime rejectedAt) { this.rejectedAt = rejectedAt; }
    public String getRejectReason() { return rejectReason; }
    public void setRejectReason(String rejectReason) { this.rejectReason = rejectReason; }
    public Long getCreatedBy() { return createdBy; }
    public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

    public Long getCandidatePositionId() { return candidatePositionId; }
    public void setCandidatePositionId(Long candidatePositionId) { this.candidatePositionId = candidatePositionId; }
    public Long getRequestId() { return requestId; }
    public void setRequestId(Long requestId) { this.requestId = requestId; }
    public Long getPostingId() { return postingId; }
    public void setPostingId(Long postingId) { this.postingId = postingId; }
    public Long getPositionId() { return positionId; }
    public void setPositionId(Long positionId) { this.positionId = positionId; }
    public String getEmploymentType() { return employmentType; }
    public void setEmploymentType(String employmentType) { this.employmentType = employmentType; }
    public BigDecimal getSalaryBase() { return salaryBase; }
    public void setSalaryBase(BigDecimal salaryBase) { this.salaryBase = salaryBase; }
    public Integer getSalaryMonthCount() { return salaryMonthCount; }
    public void setSalaryMonthCount(Integer salaryMonthCount) { this.salaryMonthCount = salaryMonthCount; }
    public LocalDate getExpectedEntryDate() { return expectedEntryDate; }
    public void setExpectedEntryDate(LocalDate expectedEntryDate) { this.expectedEntryDate = expectedEntryDate; }
    public Integer getProbationMonths() { return probationMonths; }
    public void setProbationMonths(Integer probationMonths) { this.probationMonths = probationMonths; }
    public String getWorkLocation() { return workLocation; }
    public void setWorkLocation(String workLocation) { this.workLocation = workLocation; }
    public Long getApprovalInstanceId() { return approvalInstanceId; }
    public void setApprovalInstanceId(Long approvalInstanceId) { this.approvalInstanceId = approvalInstanceId; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }
    public String getSentMessageId() { return sentMessageId; }
    public void setSentMessageId(String sentMessageId) { this.sentMessageId = sentMessageId; }
    public LocalDateTime getExpiredAt() { return expiredAt; }
    public void setExpiredAt(LocalDateTime expiredAt) { this.expiredAt = expiredAt; }
    public Long getExpiredBy() { return expiredBy; }
    public void setExpiredBy(Long expiredBy) { this.expiredBy = expiredBy; }
    public LocalDateTime getAcceptedAt() { return acceptedAt; }
    public void setAcceptedAt(LocalDateTime acceptedAt) { this.acceptedAt = acceptedAt; }
    public LocalDateTime getDeclinedAt() { return declinedAt; }
    public void setDeclinedAt(LocalDateTime declinedAt) { this.declinedAt = declinedAt; }
    public Long getDeclinedBy() { return declinedBy; }
    public void setDeclinedBy(Long declinedBy) { this.declinedBy = declinedBy; }
}