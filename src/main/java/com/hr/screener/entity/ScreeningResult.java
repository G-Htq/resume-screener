package com.hr.screener.entity;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * 筛选结果实体
 */
@Entity
@Table(name = "screening_results")
public class ScreeningResult extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "resume_id")
    private Resume resume;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "job_id")
    private JobRequirement job;

    /** 综合得分 0-100 */
    private int totalScore;

    /** 推荐等级：强烈推荐 / 推荐 / 待定 / 不推荐 */
    private String recommendation;

    /** 学历匹配分析 */
    @Column(length = 500)
    private String educationAnalysis;

    /** 经验匹配分析 */
    @Column(length = 500)
    private String experienceAnalysis;

    /** 技能匹配分析 */
    @Column(length = 500)
    private String skillsAnalysis;

    /** 匹配到的技能 */
    @Column(length = 500)
    private String matchedSkills;

    /** 缺少的技能 */
    @Column(length = 500)
    private String missingSkills;

    /** 亮点 */
    @Column(length = 1000)
    private String highlights;

    /** 顾虑/风险 */
    @Column(length = 1000)
    private String concerns;

    /** 一句话总结 */
    @Column(length = 500)
    private String summary;

    /** 使用的LLM提供商 */
    @Column(length = 50)
    private String llmProvider;

    /** 关键词匹配命中列表（逗号分隔，如 Java✓,Python✓,数据分析✗） */
    @Column(length = 1000)
    private String keywordMatch;

    /** 关键词匹配度（命中数/总数 * 100） */
    private int keywordScore;

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Resume getResume() { return resume; }
    public void setResume(Resume resume) { this.resume = resume; }
    public JobRequirement getJob() { return job; }
    public void setJob(JobRequirement job) { this.job = job; }
    public int getTotalScore() { return totalScore; }
    public void setTotalScore(int totalScore) { this.totalScore = totalScore; }
    public String getRecommendation() { return recommendation; }
    public void setRecommendation(String recommendation) { this.recommendation = recommendation; }
    public String getEducationAnalysis() { return educationAnalysis; }
    public void setEducationAnalysis(String educationAnalysis) { this.educationAnalysis = educationAnalysis; }
    public String getExperienceAnalysis() { return experienceAnalysis; }
    public void setExperienceAnalysis(String experienceAnalysis) { this.experienceAnalysis = experienceAnalysis; }
    public String getSkillsAnalysis() { return skillsAnalysis; }
    public void setSkillsAnalysis(String skillsAnalysis) { this.skillsAnalysis = skillsAnalysis; }
    public String getMatchedSkills() { return matchedSkills; }
    public void setMatchedSkills(String matchedSkills) { this.matchedSkills = matchedSkills; }
    public String getMissingSkills() { return missingSkills; }
    public void setMissingSkills(String missingSkills) { this.missingSkills = missingSkills; }
    public String getHighlights() { return highlights; }
    public void setHighlights(String highlights) { this.highlights = highlights; }
    public String getConcerns() { return concerns; }
    public void setConcerns(String concerns) { this.concerns = concerns; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public String getLlmProvider() { return llmProvider; }
    public void setLlmProvider(String llmProvider) { this.llmProvider = llmProvider; }
    public String getKeywordMatch() { return keywordMatch; }
    public void setKeywordMatch(String keywordMatch) { this.keywordMatch = keywordMatch; }
    public int getKeywordScore() { return keywordScore; }
    public void setKeywordScore(int keywordScore) { this.keywordScore = keywordScore; }
    public LocalDateTime getScreenedAt() { return getCreatedAt(); }
    public void setScreenedAt(LocalDateTime screenedAt) { setCreatedAt(screenedAt); }
}
