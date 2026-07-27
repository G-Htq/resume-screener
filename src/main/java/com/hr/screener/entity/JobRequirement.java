package com.hr.screener.entity;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

/**
 * 岗位需求实体 — 支持 HR 自定义 CRUD 和权重调整
 */
@Entity
@Table(name = "job_requirements")
public class JobRequirement extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 岗位名称 */
    @Column(nullable = false)
    private String jobName;

    /** 岗位类型：TECH(技术) / SALES(销售) / MANAGEMENT(管理) / ADMIN(行政) / MEDICAL(医疗) / FINANCE(财务) / OTHER(其他) */
    @Column(length = 20)
    private String jobType = "OTHER";

    /** 所属部门 */
    private String department;

    // ========== 学历要求 ==========
    /** 最低学历（高中/大专/本科/硕士/博士） */
    private String minEducation;

    /** 偏好专业（逗号分隔） */
    private String preferredMajors;

    // ========== 经验要求 ==========
    /** 最低工作年限 */
    private int minWorkYears = 0;

    /** 最高工作年限 */
    private int maxWorkYears = 99;

    /** 偏好行业/领域（逗号分隔） */
    private String preferredFields;

    // ========== 技能要求 ==========
    /** 必备技能（逗号分隔） */
    @Column(length = 1000)
    private String mustHaveSkills;

    /** 加分技能（逗号分隔） */
    @Column(length = 1000)
    private String niceToHaveSkills;

    /** 预设关键词（逗号分隔，如 Java,Python,数据分析,Spring,MySQL） */
    @Column(length = 1000)
    private String keywords;


    // ========== 其他要求 ==========
    /** 最低年龄 */
    private int minAge = 18;

    /** 最高年龄 */
    private int maxAge = 65;

    /** 工作地点 */
    private String location;

    /** 备注说明 */
    @Column(length = 2000)
    private String remarks;

    // ========== 权重配置（HR 可调） ==========
    /** 学历权重（0-1） */
    private double weightEducation = 0.20;

    /** 经验权重（0-1） */
    private double weightExperience = 0.30;

    /** 技能权重（0-1） */
    private double weightSkills = 0.40;

    /** 其他权重（0-1） */
    private double weightOther = 0.10;

    /** 关联的人力编制计划ID（可为空，表示非编制内招聘） */
    private Long manpowerPlanId;

    /** 状态：启用/停用 */
    private boolean active = true;

    /** 招聘人数（默认1） */
    private Integer headcount = 1;

    /** 紧急程度：high(紧急) / normal(正常) / low(不急)，默认 normal */
    @Column(length = 10)
    private String urgency = "normal";

    // ========== Getters and Setters ==========
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getJobName() { return jobName; }
    public void setJobName(String jobName) { this.jobName = jobName; }
    public String getJobType() { return jobType; }
    public void setJobType(String jobType) { this.jobType = jobType; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }
    public String getMinEducation() { return minEducation; }
    public void setMinEducation(String minEducation) { this.minEducation = minEducation; }
    public String getPreferredMajors() { return preferredMajors; }
    public void setPreferredMajors(String preferredMajors) { this.preferredMajors = preferredMajors; }
    public int getMinWorkYears() { return minWorkYears; }
    public void setMinWorkYears(int minWorkYears) { this.minWorkYears = minWorkYears; }
    public int getMaxWorkYears() { return maxWorkYears; }
    public void setMaxWorkYears(int maxWorkYears) { this.maxWorkYears = maxWorkYears; }
    public String getPreferredFields() { return preferredFields; }
    public void setPreferredFields(String preferredFields) { this.preferredFields = preferredFields; }
    public String getMustHaveSkills() { return mustHaveSkills; }
    public void setMustHaveSkills(String mustHaveSkills) { this.mustHaveSkills = mustHaveSkills; }
    public String getNiceToHaveSkills() { return niceToHaveSkills; }
    public void setNiceToHaveSkills(String niceToHaveSkills) { this.niceToHaveSkills = niceToHaveSkills; }
    public String getKeywords() { return keywords; }
    public void setKeywords(String keywords) { this.keywords = keywords; }
    public int getMinAge() { return minAge; }
    public void setMinAge(int minAge) { this.minAge = minAge; }
    public int getMaxAge() { return maxAge; }
    public void setMaxAge(int maxAge) { this.maxAge = maxAge; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public String getRemarks() { return remarks; }
    public void setRemarks(String remarks) { this.remarks = remarks; }
    public double getWeightEducation() { return weightEducation; }
    public void setWeightEducation(double weightEducation) { this.weightEducation = weightEducation; }
    public double getWeightExperience() { return weightExperience; }
    public void setWeightExperience(double weightExperience) { this.weightExperience = weightExperience; }
    public double getWeightSkills() { return weightSkills; }
    public void setWeightSkills(double weightSkills) { this.weightSkills = weightSkills; }
    public double getWeightOther() { return weightOther; }
    public void setWeightOther(double weightOther) { this.weightOther = weightOther; }
    public Long getManpowerPlanId() { return manpowerPlanId; }
    public void setManpowerPlanId(Long manpowerPlanId) { this.manpowerPlanId = manpowerPlanId; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Integer getHeadcount() { return headcount; }
    public void setHeadcount(Integer headcount) { this.headcount = headcount; }
    public String getUrgency() { return urgency; }
    public void setUrgency(String urgency) { this.urgency = urgency; }
}
