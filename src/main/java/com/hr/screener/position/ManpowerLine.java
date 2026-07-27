package com.hr.screener.position;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 编制明细行：一个计划下每部门每岗位一行。
 *
 * <p>唯一键：tenant + plan + department + position + employment_type。
 * gap_count = headcount - current_count，由应用层维护。
 * position_name 为快照，避免 position 被删除后失联。
 */
@Entity
@Table(name = "hr_manpower_line",
        uniqueConstraints = @UniqueConstraint(
                name = "hr_manpower_line_tenant_plan_dept_pos_type_key",
                columnNames = {"tenant_id", "plan_id", "department_id", "position_id", "employment_type"}))
public class ManpowerLine extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "plan_id", nullable = false)
    private Long planId;

    @Column(name = "department_id", nullable = false)
    private Long departmentId;

    @Column(name = "position_id")
    private Long positionId;

    @Column(name = "position_name", nullable = false, length = 100)
    private String positionName;

    /** FULL_TIME/PART_TIME/CONTRACT/INTERN */
    @Column(name = "employment_type", length = 20)
    private String employmentType = "FULL_TIME";

    @Column(nullable = false)
    private Integer headcount = 0;

    @Column(name = "current_count", nullable = false)
    private Integer currentCount = 0;

    @Column(name = "gap_count", nullable = false)
    private Integer gapCount = 0;

    @Column(length = 500)
    private String note;

    @Column(name = "lifecycle_status", nullable = false, length = 20)
    private String lifecycleStatus = "ACTIVE";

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
    public Long getPlanId() { return planId; }
    public void setPlanId(Long planId) { this.planId = planId; }
    public Long getDepartmentId() { return departmentId; }
    public void setDepartmentId(Long departmentId) { this.departmentId = departmentId; }
    public Long getPositionId() { return positionId; }
    public void setPositionId(Long positionId) { this.positionId = positionId; }
    public String getPositionName() { return positionName; }
    public void setPositionName(String positionName) { this.positionName = positionName; }
    public String getEmploymentType() { return employmentType; }
    public void setEmploymentType(String employmentType) { this.employmentType = employmentType; }
    public Integer getHeadcount() { return headcount; }
    public void setHeadcount(Integer headcount) { this.headcount = headcount; }
    public Integer getCurrentCount() { return currentCount; }
    public void setCurrentCount(Integer currentCount) { this.currentCount = currentCount; }
    public Integer getGapCount() { return gapCount; }
    public void setGapCount(Integer gapCount) { this.gapCount = gapCount; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }

    /** 重新计算缺口：gap = headcount - current（不小于 0） */
    public void recalcGap() {
        int head = headcount == null ? 0 : headcount;
        int current = currentCount == null ? 0 : currentCount;
        this.gapCount = Math.max(0, head - current);
    }
}
