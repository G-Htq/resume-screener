package com.hr.screener.entity;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * 简历实体
 */
@Entity
@Table(name = "resumes")
public class Resume extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 原始文件名 */
    private String fileName;

    /** 存储路径 */
    private String filePath;

    /** 候选人姓名（由 LLM 提取） */
    private String candidateName;

    /** 手机号 */
    private String phone;

    /** 邮箱 */
    private String email;

    /** 性别 */
    private String gender;

    /** 年龄 */
    private int age;

    /** 最高学历 */
    private String education;

    /** 毕业院校 */
    private String school;

    /** 专业 */
    private String major;

    /** 工作年限 */
    private double workYears;

    /** 技能列表（JSON 数组字符串） */
    @Column(length = 2000)
    private String skills;

    /** 工作经历摘要（JSON 数组字符串） */
    @Column(length = 5000)
    private String workExperiences;

    /** 自我评价 */
    @Column(length = 2000)
    private String selfEvaluation;

    /** 提取的原始文本（截断保存） */
    @Column(length = 10000)
    private String rawText;

    /** 解析状态：PENDING / PARSED / FAILED */
    @Column(columnDefinition = "varchar(20) default 'PENDING'")
    private String status;

    /** 去重状态：NEW / DUPLICATE / PENDING_CONFIRM */
    @Column(columnDefinition = "varchar(20) default 'NEW'")
    private String dedupStatus;

    /** 候选人意向岗位（从简历中提取的求职意向） */
    @Column(length = 500)
    private String intentPosition;

    /** AI意向分析报告（JSON格式，包含推荐岗位列表和理由） */
    @Column(columnDefinition = "TEXT", length = 5000)
    private String intentAnalysis;

    /** 推荐岗位摘要（如"Java开发工程师(85分), 后端架构师(78分)"） */
    @Column(length = 2000)
    private String suggestedJobs;

    /** 关联的重复简历ID（如果检测到重复） */
    private Long duplicateOfId;

    /** 生命周期：ACTIVE / DELETED（普通查询仅返回 ACTIVE） */
    @Enumerated(EnumType.STRING)
    @Column(name = "lifecycle_status", nullable = false, length = 20)
    private LifecycleStatus lifecycleStatus = LifecycleStatus.ACTIVE;

    private LocalDateTime deletedAt;
    private Long deletedBy;

    @Column(length = 500)
    private String deleteReason;


    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }
    public String getFilePath() { return filePath; }
    public void setFilePath(String filePath) { this.filePath = filePath; }
    public String getCandidateName() { return candidateName; }
    public void setCandidateName(String candidateName) { this.candidateName = candidateName; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }
    public int getAge() { return age; }
    public void setAge(int age) { this.age = age; }
    public String getEducation() { return education; }
    public void setEducation(String education) { this.education = education; }
    public String getSchool() { return school; }
    public void setSchool(String school) { this.school = school; }
    public String getMajor() { return major; }
    public void setMajor(String major) { this.major = major; }
    public double getWorkYears() { return workYears; }
    public void setWorkYears(double workYears) { this.workYears = workYears; }
    public String getSkills() { return skills; }
    public void setSkills(String skills) { this.skills = skills; }
    public String getWorkExperiences() { return workExperiences; }
    public void setWorkExperiences(String workExperiences) { this.workExperiences = workExperiences; }
    public String getSelfEvaluation() { return selfEvaluation; }
    public void setSelfEvaluation(String selfEvaluation) { this.selfEvaluation = selfEvaluation; }
    public String getRawText() { return rawText; }
    public void setRawText(String rawText) { this.rawText = rawText; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getDedupStatus() { return dedupStatus; }
    public void setDedupStatus(String dedupStatus) { this.dedupStatus = dedupStatus; }
    public Long getDuplicateOfId() { return duplicateOfId; }
    public void setDuplicateOfId(Long duplicateOfId) { this.duplicateOfId = duplicateOfId; }
    public String getIntentPosition() { return intentPosition; }
    public void setIntentPosition(String intentPosition) { this.intentPosition = intentPosition; }
    public String getIntentAnalysis() { return intentAnalysis; }
    public void setIntentAnalysis(String intentAnalysis) { this.intentAnalysis = intentAnalysis; }
    public String getSuggestedJobs() { return suggestedJobs; }
    public void setSuggestedJobs(String suggestedJobs) { this.suggestedJobs = suggestedJobs; }
    public LifecycleStatus getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(LifecycleStatus lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }
    public LocalDateTime getDeletedAt() { return deletedAt; }
    public void setDeletedAt(LocalDateTime deletedAt) { this.deletedAt = deletedAt; }
    public Long getDeletedBy() { return deletedBy; }
    public void setDeletedBy(Long deletedBy) { this.deletedBy = deletedBy; }
    public String getDeleteReason() { return deleteReason; }
    public void setDeleteReason(String deleteReason) { this.deleteReason = deleteReason; }
    public LocalDateTime getUploadedAt() { return getCreatedAt(); }
    public void setUploadedAt(LocalDateTime uploadedAt) { setCreatedAt(uploadedAt); }
}
