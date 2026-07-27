package com.hr.screener.candidate;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 候选人主档 — 一个自然人在租户内的唯一档案。
 *
 * <p>去重规则：(手机号 OR 邮箱) 命中即视为同一候选人；姓名+生日作为辅助匹配。
 * 一个 candidate 可关联多份 ResumeV2（不同岗位/不同版本）。
 *
 * <p>生命周期：ACTIVE / BLACKLISTED / DELETED
 */
@Entity
@Table(name = "hr_candidate",
        uniqueConstraints = @UniqueConstraint(
                name = "hr_candidate_tenant_code_key",
                columnNames = {"tenant_id", "candidate_code"}))
public class Candidate extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "candidate_code", nullable = false, length = 50)
    private String candidateCode;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    /** 加密后的手机号（应用层加密） */
    @Column(name = "phone_encrypted", length = 200)
    private String phoneEncrypted;

    /** 手机号哈希（用于等值检索） */
    @Column(name = "phone_hash", length = 100)
    private String phoneHash;

    /** 加密后的邮箱 */
    @Column(name = "email_encrypted", length = 200)
    private String emailEncrypted;

    /** 邮箱哈希 */
    @Column(name = "email_hash", length = 100)
    private String emailHash;

    @Column(length = 10)
    private String gender;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    /** MANUAL / EMAIL_IMPORT / DINGTALK_REFERRAL / THIRD_PARTY */
    @Column(length = 30)
    private String source = "MANUAL";

    @Column(name = "current_intent", length = 500)
    private String currentIntent;

    /** JSON 数组字符串，如 ["Java","后端","高潜"] */
    @Column(length = 1000)
    private String tags;

    /** ACTIVE / BLACKLISTED / DELETED */
    @Column(name = "lifecycle_status", nullable = false, length = 20)
    private String lifecycleStatus = "ACTIVE";

    @Column(name = "blacklist_reason", length = 500)
    private String blacklistReason;

    @Column(name = "blacklisted_at")
    private LocalDateTime blacklistedAt;

    @Column(name = "blacklisted_by")
    private Long blacklistedBy;

    /** 主简历 ID（指向 hr_resume_v2.id） */
    @Column(name = "primary_resume_id")
    private Long primaryResumeId;

    @Column(name = "created_by")
    private Long createdBy;

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getCandidateCode() { return candidateCode; }
    public void setCandidateCode(String candidateCode) { this.candidateCode = candidateCode; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getPhoneEncrypted() { return phoneEncrypted; }
    public void setPhoneEncrypted(String phoneEncrypted) { this.phoneEncrypted = phoneEncrypted; }
    public String getPhoneHash() { return phoneHash; }
    public void setPhoneHash(String phoneHash) { this.phoneHash = phoneHash; }
    public String getEmailEncrypted() { return emailEncrypted; }
    public void setEmailEncrypted(String emailEncrypted) { this.emailEncrypted = emailEncrypted; }
    public String getEmailHash() { return emailHash; }
    public void setEmailHash(String emailHash) { this.emailHash = emailHash; }
    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }
    public LocalDate getBirthDate() { return birthDate; }
    public void setBirthDate(LocalDate birthDate) { this.birthDate = birthDate; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getCurrentIntent() { return currentIntent; }
    public void setCurrentIntent(String currentIntent) { this.currentIntent = currentIntent; }
    public String getTags() { return tags; }
    public void setTags(String tags) { this.tags = tags; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }
    public String getBlacklistReason() { return blacklistReason; }
    public void setBlacklistReason(String blacklistReason) { this.blacklistReason = blacklistReason; }
    public LocalDateTime getBlacklistedAt() { return blacklistedAt; }
    public void setBlacklistedAt(LocalDateTime blacklistedAt) { this.blacklistedAt = blacklistedAt; }
    public Long getBlacklistedBy() { return blacklistedBy; }
    public void setBlacklistedBy(Long blacklistedBy) { this.blacklistedBy = blacklistedBy; }
    public Long getPrimaryResumeId() { return primaryResumeId; }
    public void setPrimaryResumeId(Long primaryResumeId) { this.primaryResumeId = primaryResumeId; }
    public Long getCreatedBy() { return createdBy; }
    public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }
}
