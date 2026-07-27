package com.hr.screener.candidate;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 简历主表（V2）— 一份原始文件 + 一份解析结果。
 *
 * <p>与 Candidate 是 N:1：一个候选人可有多份简历（不同岗位/不同版本）。
 * 与旧 resumes 表通过 legacy_resume_id 双写过渡。
 *
 * <p>解析状态：PENDING / PARSING / PARSED / FAILED
 * 去重状态：NEW / DUPLICATE / MERGED
 */
@Entity
@Table(name = "hr_resume_v2")
public class ResumeV2 extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "candidate_id", nullable = false)
    private Long candidateId;

    /** 同一候选人多次投递的简历版本号 */
    @Column(name = "resume_version", nullable = false)
    private Integer resumeVersion = 1;

    @Column(name = "file_name", length = 500)
    private String fileName;

    @Column(name = "file_path", length = 1000)
    private String filePath;

    @Column(name = "file_size")
    private Long fileSize;

    /** 文件哈希，用于幂等去重 */
    @Column(name = "file_hash", length = 100)
    private String fileHash;

    @Column(name = "raw_text", columnDefinition = "TEXT")
    private String rawText;

    /** PENDING / PARSING / PARSED / FAILED */
    @Column(name = "parse_status", nullable = false, length = 20)
    private String parseStatus = "PENDING";

    @Column(name = "parsed_at")
    private LocalDateTime parsedAt;

    /** NEW / DUPLICATE / MERGED */
    @Column(name = "dedup_status", nullable = false, length = 20)
    private String dedupStatus = "NEW";

    @Column(name = "duplicate_of_id")
    private Long duplicateOfId;

    // 解析提取的结构化字段（冗余，便于快速检索）
    @Column(name = "extracted_name", length = 100)
    private String extractedName;

    @Column(name = "extracted_phone", length = 100)
    private String extractedPhone;

    @Column(name = "extracted_email", length = 200)
    private String extractedEmail;

    @Column(name = "extracted_education", length = 20)
    private String extractedEducation;

    @Column(name = "extracted_work_years")
    private Double extractedWorkYears = 0.0;

    @Column(name = "extracted_skills", length = 2000)
    private String extractedSkills;

    @Column(name = "self_evaluation", columnDefinition = "TEXT")
    private String selfEvaluation;

    /** EMAIL_IMPORT / MANUAL_UPLOAD / REFERRAL / THIRD_PARTY */
    @Column(length = 30)
    private String source = "MANUAL_UPLOAD";

    /** 旧表 resumes.id（双写过渡） */
    @Column(name = "legacy_resume_id")
    private Long legacyResumeId;

    @Column(nullable = false)
    private Integer version = 0;

    @Column(name = "lifecycle_status", nullable = false, length = 20)
    private String lifecycleStatus = "ACTIVE";

    @Column(name = "created_by")
    private Long createdBy;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getCandidateId() { return candidateId; }
    public void setCandidateId(Long candidateId) { this.candidateId = candidateId; }
    public Integer getResumeVersion() { return resumeVersion; }
    public void setResumeVersion(Integer resumeVersion) { this.resumeVersion = resumeVersion; }
    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }
    public String getFilePath() { return filePath; }
    public void setFilePath(String filePath) { this.filePath = filePath; }
    public Long getFileSize() { return fileSize; }
    public void setFileSize(Long fileSize) { this.fileSize = fileSize; }
    public String getFileHash() { return fileHash; }
    public void setFileHash(String fileHash) { this.fileHash = fileHash; }
    public String getRawText() { return rawText; }
    public void setRawText(String rawText) { this.rawText = rawText; }
    public String getParseStatus() { return parseStatus; }
    public void setParseStatus(String parseStatus) { this.parseStatus = parseStatus; }
    public LocalDateTime getParsedAt() { return parsedAt; }
    public void setParsedAt(LocalDateTime parsedAt) { this.parsedAt = parsedAt; }
    public String getDedupStatus() { return dedupStatus; }
    public void setDedupStatus(String dedupStatus) { this.dedupStatus = dedupStatus; }
    public Long getDuplicateOfId() { return duplicateOfId; }
    public void setDuplicateOfId(Long duplicateOfId) { this.duplicateOfId = duplicateOfId; }
    public String getExtractedName() { return extractedName; }
    public void setExtractedName(String extractedName) { this.extractedName = extractedName; }
    public String getExtractedPhone() { return extractedPhone; }
    public void setExtractedPhone(String extractedPhone) { this.extractedPhone = extractedPhone; }
    public String getExtractedEmail() { return extractedEmail; }
    public void setExtractedEmail(String extractedEmail) { this.extractedEmail = extractedEmail; }
    public String getExtractedEducation() { return extractedEducation; }
    public void setExtractedEducation(String extractedEducation) { this.extractedEducation = extractedEducation; }
    public Double getExtractedWorkYears() { return extractedWorkYears; }
    public void setExtractedWorkYears(Double extractedWorkYears) { this.extractedWorkYears = extractedWorkYears; }
    public String getExtractedSkills() { return extractedSkills; }
    public void setExtractedSkills(String extractedSkills) { this.extractedSkills = extractedSkills; }
    public String getSelfEvaluation() { return selfEvaluation; }
    public void setSelfEvaluation(String selfEvaluation) { this.selfEvaluation = selfEvaluation; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public Long getLegacyResumeId() { return legacyResumeId; }
    public void setLegacyResumeId(Long legacyResumeId) { this.legacyResumeId = legacyResumeId; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }
    public Long getCreatedBy() { return createdBy; }
    public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }
}
