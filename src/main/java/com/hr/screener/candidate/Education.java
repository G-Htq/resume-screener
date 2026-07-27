package com.hr.screener.candidate;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDate;

/**
 * 教育经历 — 与 ResumeV2 是 N:1。
 *
 * <p>degree：HIGH_SCHOOL / ASSOCIATE / BACHELOR / MASTER / DOCTORATE / OTHER
 */
@Entity
@Table(name = "hr_education")
public class Education extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "resume_v2_id", nullable = false)
    private Long resumeV2Id;

    @Column(name = "school_name", nullable = false, length = 200)
    private String schoolName;

    @Column(length = 200)
    private String major;

    @Column(length = 20)
    private String degree;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "is_highest", nullable = false)
    private Boolean isHighest = false;

    @Column(length = 20)
    private String gpa;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;

    @Column(name = "lifecycle_status", nullable = false, length = 20)
    private String lifecycleStatus = "ACTIVE";

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getResumeV2Id() { return resumeV2Id; }
    public void setResumeV2Id(Long resumeV2Id) { this.resumeV2Id = resumeV2Id; }
    public String getSchoolName() { return schoolName; }
    public void setSchoolName(String schoolName) { this.schoolName = schoolName; }
    public String getMajor() { return major; }
    public void setMajor(String major) { this.major = major; }
    public String getDegree() { return degree; }
    public void setDegree(String degree) { this.degree = degree; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public Boolean getIsHighest() { return isHighest; }
    public void setIsHighest(Boolean isHighest) { this.isHighest = isHighest; }
    public String getGpa() { return gpa; }
    public void setGpa(String gpa) { this.gpa = gpa; }
    public Integer getSortOrder() { return sortOrder; }
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }
}
