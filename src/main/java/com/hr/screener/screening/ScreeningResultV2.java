package com.hr.screener.screening;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 智能筛选结果（V2）。
 *
 * <p>一条记录 = 一份简历 × 一个岗位 × 一个规则版本 的评分快照。
 * 幂等键：(tenant_id, resume_v2_id, position_id, rule_set_version) — 同版本规则重复筛选为 update。
 *
 * <p>完成标准：
 * <ul>
 *   <li>结果可复现：rule_set_id + rule_set_version + llm_request_hash + raw_llm_response</li>
 *   <li>人工可覆盖：review_status (AUTO/CONFIRMED/OVERRIDDEN/REJECTED) + ScreeningReview 记录</li>
 * </ul>
 */
@Entity
@Table(name = "hr_screening_result_v2",
        uniqueConstraints = @UniqueConstraint(
                name = "hr_screening_result_v2_tenant_resume_pos_rule_key",
                columnNames = {"tenant_id", "resume_v2_id", "position_id", "rule_set_version"}))
public class ScreeningResultV2 extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 关联的 candidate_position，用于推进 stage（可空） */
    @Column(name = "candidate_position_id")
    private Long candidatePositionId;

    @Column(name = "resume_v2_id", nullable = false)
    private Long resumeV2Id;

    @Column(name = "position_id")
    private Long positionId;

    /** 绑定的规则集（可空：使用默认规则时） */
    @Column(name = "rule_set_id")
    private Long ruleSetId;

    /** 规则版本快照 */
    @Column(name = "rule_set_version")
    private Integer ruleSetVersion;

    // ===== LLM 调用元信息 =====
    @Column(name = "llm_provider", length = 50)
    private String llmProvider;

    @Column(name = "llm_request_hash", length = 100)
    private String llmRequestHash;

    @Column(name = "raw_llm_response", columnDefinition = "TEXT")
    private String rawLlmResponse;

    // ===== 分项评分（0-100）=====
    @Column(name = "education_score", nullable = false)
    private Integer educationScore = 0;

    @Column(name = "experience_score", nullable = false)
    private Integer experienceScore = 0;

    @Column(name = "skills_score", nullable = false)
    private Integer skillsScore = 0;

    @Column(name = "other_score", nullable = false)
    private Integer otherScore = 0;

    /** 加权总分（按规则权重计算） */
    @Column(name = "total_score", nullable = false)
    private Integer totalScore = 0;

    /** STRONG_RECOMMEND / RECOMMEND / PENDING / NOT_RECOMMEND */
    @Column(nullable = false, length = 30)
    private String recommendation = "PENDING";

    // ===== 技能匹配 =====
    @Column(name = "matched_skills", length = 1000)
    private String matchedSkills;

    @Column(name = "missing_skills", length = 1000)
    private String missingSkills;

    /** 证据 JSON: [{"dimension":"education","fact":"本科 985","score":90}, ...] */
    @Column(columnDefinition = "TEXT")
    private String evidence;

    /** 风险 JSON: [{"level":"HIGH","desc":"工作年限不足"}, ...] */
    @Column(columnDefinition = "TEXT")
    private String risks;

    // ===== 关键词匹配 =====
    @Column(name = "keyword_match", length = 2000)
    private String keywordMatch;

    @Column(name = "keyword_score", nullable = false)
    private Integer keywordScore = 0;

    // ===== 文本分析摘要 =====
    @Column(length = 1000)
    private String highlights;

    @Column(length = 1000)
    private String concerns;

    @Column(length = 1000)
    private String summary;

    // ===== 复核状态 =====
    /** AUTO / CONFIRMED / OVERRIDDEN / REJECTED */
    @Column(name = "review_status", nullable = false, length = 20)
    private String reviewStatus = "AUTO";

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    /** 人工覆盖后的最终得分（仅 OVERRIDDEN） */
    @Column(name = "final_score")
    private Integer finalScore;

    /** 人工覆盖后的最终推荐（仅 OVERRIDDEN） */
    @Column(name = "final_recommendation", length = 30)
    private String finalRecommendation;

    /** 双写过渡：旧 screening_results.id */
    @Column(name = "legacy_screening_result_id")
    private Long legacyScreeningResultId;

    @Column(nullable = false)
    private Integer version = 0;

    @Column(name = "lifecycle_status", nullable = false, length = 20)
    private String lifecycleStatus = "ACTIVE";

    @Column(name = "created_by")
    private Long createdBy;

    // ===== Getters / Setters =====
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getCandidatePositionId() { return candidatePositionId; }
    public void setCandidatePositionId(Long candidatePositionId) { this.candidatePositionId = candidatePositionId; }
    public Long getResumeV2Id() { return resumeV2Id; }
    public void setResumeV2Id(Long resumeV2Id) { this.resumeV2Id = resumeV2Id; }
    public Long getPositionId() { return positionId; }
    public void setPositionId(Long positionId) { this.positionId = positionId; }
    public Long getRuleSetId() { return ruleSetId; }
    public void setRuleSetId(Long ruleSetId) { this.ruleSetId = ruleSetId; }
    public Integer getRuleSetVersion() { return ruleSetVersion; }
    public void setRuleSetVersion(Integer ruleSetVersion) { this.ruleSetVersion = ruleSetVersion; }
    public String getLlmProvider() { return llmProvider; }
    public void setLlmProvider(String llmProvider) { this.llmProvider = llmProvider; }
    public String getLlmRequestHash() { return llmRequestHash; }
    public void setLlmRequestHash(String llmRequestHash) { this.llmRequestHash = llmRequestHash; }
    public String getRawLlmResponse() { return rawLlmResponse; }
    public void setRawLlmResponse(String rawLlmResponse) { this.rawLlmResponse = rawLlmResponse; }
    public Integer getEducationScore() { return educationScore; }
    public void setEducationScore(Integer educationScore) { this.educationScore = educationScore; }
    public Integer getExperienceScore() { return experienceScore; }
    public void setExperienceScore(Integer experienceScore) { this.experienceScore = experienceScore; }
    public Integer getSkillsScore() { return skillsScore; }
    public void setSkillsScore(Integer skillsScore) { this.skillsScore = skillsScore; }
    public Integer getOtherScore() { return otherScore; }
    public void setOtherScore(Integer otherScore) { this.otherScore = otherScore; }
    public Integer getTotalScore() { return totalScore; }
    public void setTotalScore(Integer totalScore) { this.totalScore = totalScore; }
    public String getRecommendation() { return recommendation; }
    public void setRecommendation(String recommendation) { this.recommendation = recommendation; }
    public String getMatchedSkills() { return matchedSkills; }
    public void setMatchedSkills(String matchedSkills) { this.matchedSkills = matchedSkills; }
    public String getMissingSkills() { return missingSkills; }
    public void setMissingSkills(String missingSkills) { this.missingSkills = missingSkills; }
    public String getEvidence() { return evidence; }
    public void setEvidence(String evidence) { this.evidence = evidence; }
    public String getRisks() { return risks; }
    public void setRisks(String risks) { this.risks = risks; }
    public String getKeywordMatch() { return keywordMatch; }
    public void setKeywordMatch(String keywordMatch) { this.keywordMatch = keywordMatch; }
    public Integer getKeywordScore() { return keywordScore; }
    public void setKeywordScore(Integer keywordScore) { this.keywordScore = keywordScore; }
    public String getHighlights() { return highlights; }
    public void setHighlights(String highlights) { this.highlights = highlights; }
    public String getConcerns() { return concerns; }
    public void setConcerns(String concerns) { this.concerns = concerns; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public String getReviewStatus() { return reviewStatus; }
    public void setReviewStatus(String reviewStatus) { this.reviewStatus = reviewStatus; }
    public Long getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(Long reviewedBy) { this.reviewedBy = reviewedBy; }
    public LocalDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(LocalDateTime reviewedAt) { this.reviewedAt = reviewedAt; }
    public Integer getFinalScore() { return finalScore; }
    public void setFinalScore(Integer finalScore) { this.finalScore = finalScore; }
    public String getFinalRecommendation() { return finalRecommendation; }
    public void setFinalRecommendation(String finalRecommendation) { this.finalRecommendation = finalRecommendation; }
    public Long getLegacyScreeningResultId() { return legacyScreeningResultId; }
    public void setLegacyScreeningResultId(Long legacyScreeningResultId) { this.legacyScreeningResultId = legacyScreeningResultId; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }
    public Long getCreatedBy() { return createdBy; }
    public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

    /**
     * 返回生效得分：人工覆盖则返回 final_score，否则返回 total_score。
     */
    public Integer effectiveScore() {
        return "OVERRIDDEN".equals(reviewStatus) && finalScore != null ? finalScore : totalScore;
    }

    /**
     * 返回生效推荐：人工覆盖则返回 final_recommendation，否则返回 recommendation。
     */
    public String effectiveRecommendation() {
        return "OVERRIDDEN".equals(reviewStatus) && finalRecommendation != null
                ? finalRecommendation : recommendation;
    }
}
