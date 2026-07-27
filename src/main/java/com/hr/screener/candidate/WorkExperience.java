package com.hr.screener.candidate;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDate;

/**
 * 工作经历 — 与 ResumeV2 是 N:1。
 *
 * <p>end_date 为 null 表示至今；duration_months 由应用层按月计算填充。
 */
@Entity
@Table(name = "hr_work_experience")
public class WorkExperience extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "resume_v2_id", nullable = false)
    private Long resumeV2Id;

    @Column(name = "company_name", nullable = false, length = 200)
    private String companyName;

    @Column(name = "position_title", length = 200)
    private String positionTitle;

    @Column(length = 200)
    private String department;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(columnDefinition = "TEXT")
    private String description;

    /** 工作时长（按月） */
    @Column(name = "duration_months")
    private Integer durationMonths;

    @Column(name = "is_current", nullable = false)
    private Boolean isCurrent = false;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;

    @Column(name = "lifecycle_status", nullable = false, length = 20)
    private String lifecycleStatus = "ACTIVE";

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getResumeV2Id() { return resumeV2Id; }
    public void setResumeV2Id(Long resumeV2Id) { this.resumeV2Id = resumeV2Id; }
    public String getCompanyName() { return companyName; }
    public void setCompanyName(String companyName) { this.companyName = companyName; }
    public String getPositionTitle() { return positionTitle; }
    public void setPositionTitle(String positionTitle) { this.positionTitle = positionTitle; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Integer getDurationMonths() { return durationMonths; }
    public void setDurationMonths(Integer durationMonths) { this.durationMonths = durationMonths; }
    public Boolean getIsCurrent() { return isCurrent; }
    public void setIsCurrent(Boolean isCurrent) { this.isCurrent = isCurrent; }
    public Integer getSortOrder() { return sortOrder; }
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }

    /** 计算两段日期之间的月数（end 为空表示至今）。 */
    public static int calcDurationMonths(LocalDate start, LocalDate end) {
        if (start == null) return 0;
        LocalDate actualEnd = end == null ? LocalDate.now() : end;
        if (actualEnd.isBefore(start)) return 0;
        int years = actualEnd.getYear() - start.getYear();
        int months = actualEnd.getMonthValue() - start.getMonthValue();
        return years * 12 + months;
    }
}
