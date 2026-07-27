package com.hr.screener.entity;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * 人力编制规划实体。
 *
 * <p>V12 扩展：支持 plan_code、period_type、version（乐观锁）、lifecycle_status。
 * 旧字段（year/month/department_id/position_name/headcount/current_count/gap_count）
 * 保留为"旧版单行编制"的历史快照；新式编制走 plan + line 两层结构。
 */
@Entity
@Table(name = "hr_manpower_plan")
public class ManpowerPlan extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, name = "\"year\"")
    private Integer year;

    @Column(name = "\"month\"")
    private Integer month;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "department_id", nullable = false)
    private Department department;

    @Column(nullable = false, length = 100)
    private String positionName;

    @Column(nullable = false)
    private Integer headcount = 0;

    private Integer currentCount = 0;

    private Integer gapCount = 0;

    @Column(length = 500)
    private String reason;

    @Column(length = 20)
    private String status = "DRAFT";

    private Long approvedBy;

    private LocalDateTime approvedAt;

    private Long createdBy;

    // ===== V12 扩展列 =====
    @Column(name = "plan_code", length = 50)
    private String planCode;

    /** YEAR/QUARTER/MONTH */
    @Column(name = "period_type", length = 20)
    private String periodType = "YEAR";

    /** 乐观锁版本号 */
    @Column(name = "version", nullable = false)
    private Integer version = 0;

    /** ACTIVE/DELETED */
    @Column(name = "lifecycle_status", length = 20)
    private String lifecycleStatus = "ACTIVE";

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Integer getYear() { return year; }
    public void setYear(Integer year) { this.year = year; }
    public Integer getMonth() { return month; }
    public void setMonth(Integer month) { this.month = month; }
    public Department getDepartment() { return department; }
    public void setDepartment(Department department) { this.department = department; }
    public String getPositionName() { return positionName; }
    public void setPositionName(String positionName) { this.positionName = positionName; }
    public Integer getHeadcount() { return headcount; }
    public void setHeadcount(Integer headcount) { this.headcount = headcount; }
    public Integer getCurrentCount() { return currentCount; }
    public void setCurrentCount(Integer currentCount) { this.currentCount = currentCount; }
    public Integer getGapCount() { return gapCount; }
    public void setGapCount(Integer gapCount) { this.gapCount = gapCount; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getApprovedBy() { return approvedBy; }
    public void setApprovedBy(Long approvedBy) { this.approvedBy = approvedBy; }
    public LocalDateTime getApprovedAt() { return approvedAt; }
    public void setApprovedAt(LocalDateTime approvedAt) { this.approvedAt = approvedAt; }
    public Long getCreatedBy() { return createdBy; }
    public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

    public String getPlanCode() { return planCode; }
    public void setPlanCode(String planCode) { this.planCode = planCode; }
    public String getPeriodType() { return periodType; }
    public void setPeriodType(String periodType) { this.periodType = periodType; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }

    /** 重新计算缺口：gap = headcount - current（不小于 0） */
    public void recalcGap() {
        int head = headcount == null ? 0 : headcount;
        int current = currentCount == null ? 0 : currentCount;
        this.gapCount = Math.max(0, head - current);
    }
}
