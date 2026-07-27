package com.hr.screener.offer;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 入职主表 — 关联已接受 Offer。
 *
 * <p>状态机：PENDING -> IN_PROGRESS -> COMPLETED/NO_SHOW/CANCELLED
 *
 * <p>关键约束：
 * <ul>
 *   <li>唯一键：(tenant_id, offer_id) — 一个 Offer 只能创建一次入职。</li>
 *   <li>COMPLETED 时回写 ManpowerLine.current_count + 1。</li>
 *   <li>NO_SHOW 表示候选人未到岗。</li>
 * </ul>
 */
@Entity
@Table(name = "hr_onboarding",
        uniqueConstraints = @UniqueConstraint(
                name = "hr_onboarding_tenant_offer_key",
                columnNames = {"tenant_id", "offer_id"}))
public class Onboarding extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "offer_id", nullable = false)
    private Long offerId;

    @Column(name = "candidate_position_id", nullable = false)
    private Long candidatePositionId;

    @Column(name = "candidate_id", nullable = false)
    private Long candidateId;

    @Column(name = "position_id")
    private Long positionId;

    @Column(name = "department_id")
    private Long departmentId;

    @Column(name = "employment_type", length = 20)
    private String employmentType = "FULL_TIME";

    @Column(name = "expected_entry_date")
    private LocalDate expectedEntryDate;

    @Column(name = "actual_entry_date")
    private LocalDate actualEntryDate;

    @Column(name = "employee_id")
    private Long employeeId;

    @Column(name = "employee_code", length = 50)
    private String employeeCode;

    /** PENDING/IN_PROGRESS/COMPLETED/NO_SHOW/CANCELLED */
    @Column(nullable = false, length = 20)
    private String status = "PENDING";

    /** 回写的编制行 */
    @Column(name = "manpower_line_id")
    private Long manpowerLineId;

    @Column(name = "manpower_plan_id")
    private Long manpowerPlanId;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "completed_by")
    private Long completedBy;

    @Column(name = "no_show_at")
    private LocalDateTime noShowAt;

    @Column(name = "no_show_reason", length = 500)
    private String noShowReason;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "cancelled_reason", length = 500)
    private String cancelledReason;

    @Column(nullable = false)
    private Integer version = 0;

    @Column(name = "lifecycle_status", nullable = false, length = 20)
    private String lifecycleStatus = "ACTIVE";

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getOfferId() { return offerId; }
    public void setOfferId(Long offerId) { this.offerId = offerId; }
    public Long getCandidatePositionId() { return candidatePositionId; }
    public void setCandidatePositionId(Long candidatePositionId) { this.candidatePositionId = candidatePositionId; }
    public Long getCandidateId() { return candidateId; }
    public void setCandidateId(Long candidateId) { this.candidateId = candidateId; }
    public Long getPositionId() { return positionId; }
    public void setPositionId(Long positionId) { this.positionId = positionId; }
    public Long getDepartmentId() { return departmentId; }
    public void setDepartmentId(Long departmentId) { this.departmentId = departmentId; }
    public String getEmploymentType() { return employmentType; }
    public void setEmploymentType(String employmentType) { this.employmentType = employmentType; }
    public LocalDate getExpectedEntryDate() { return expectedEntryDate; }
    public void setExpectedEntryDate(LocalDate expectedEntryDate) { this.expectedEntryDate = expectedEntryDate; }
    public LocalDate getActualEntryDate() { return actualEntryDate; }
    public void setActualEntryDate(LocalDate actualEntryDate) { this.actualEntryDate = actualEntryDate; }
    public Long getEmployeeId() { return employeeId; }
    public void setEmployeeId(Long employeeId) { this.employeeId = employeeId; }
    public String getEmployeeCode() { return employeeCode; }
    public void setEmployeeCode(String employeeCode) { this.employeeCode = employeeCode; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getManpowerLineId() { return manpowerLineId; }
    public void setManpowerLineId(Long manpowerLineId) { this.manpowerLineId = manpowerLineId; }
    public Long getManpowerPlanId() { return manpowerPlanId; }
    public void setManpowerPlanId(Long manpowerPlanId) { this.manpowerPlanId = manpowerPlanId; }
    public LocalDateTime getCompletedAt() { return completedAt; }
    public void setCompletedAt(LocalDateTime completedAt) { this.completedAt = completedAt; }
    public Long getCompletedBy() { return completedBy; }
    public void setCompletedBy(Long completedBy) { this.completedBy = completedBy; }
    public LocalDateTime getNoShowAt() { return noShowAt; }
    public void setNoShowAt(LocalDateTime noShowAt) { this.noShowAt = noShowAt; }
    public String getNoShowReason() { return noShowReason; }
    public void setNoShowReason(String noShowReason) { this.noShowReason = noShowReason; }
    public LocalDateTime getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(LocalDateTime cancelledAt) { this.cancelledAt = cancelledAt; }
    public String getCancelledReason() { return cancelledReason; }
    public void setCancelledReason(String cancelledReason) { this.cancelledReason = cancelledReason; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }
    public Long getCreatedBy() { return createdBy; }
    public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
