package com.hr.screener.screening;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

/**
 * 人工复核记录（append-only）。
 *
 * <p>一条 V2 结果可有多条复核记录；最新一条决定 result.review_status。
 * 决策类型：
 * <ul>
 *   <li>CONFIRM — 人工确认机器评分有效（review_status -> CONFIRMED）</li>
 *   <li>OVERRIDE — 人工覆盖机器评分（review_status -> OVERRIDDEN，final_score/final_recommendation 生效）</li>
 *   <li>REJECT — 人工否决机器评分（review_status -> REJECTED，候选人进入 SCREEN_REJECTED 流程）</li>
 * </ul>
 */
@Entity
@Table(name = "hr_screening_review")
public class ScreeningReview extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "result_v2_id", nullable = false)
    private Long resultV2Id;

    @Column(name = "reviewer_id", nullable = false)
    private Long reviewerId;

    /** CONFIRM / OVERRIDE / REJECT */
    @Column(nullable = false, length = 20)
    private String decision;

    @Column(name = "override_total_score")
    private Integer overrideTotalScore;

    @Column(name = "override_recommendation", length = 30)
    private String overrideRecommendation;

    @Column(name = "override_evidence", columnDefinition = "TEXT")
    private String overrideEvidence;

    @Column(length = 2000)
    private String comment;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getResultV2Id() { return resultV2Id; }
    public void setResultV2Id(Long resultV2Id) { this.resultV2Id = resultV2Id; }
    public Long getReviewerId() { return reviewerId; }
    public void setReviewerId(Long reviewerId) { this.reviewerId = reviewerId; }
    public String getDecision() { return decision; }
    public void setDecision(String decision) { this.decision = decision; }
    public Integer getOverrideTotalScore() { return overrideTotalScore; }
    public void setOverrideTotalScore(Integer overrideTotalScore) { this.overrideTotalScore = overrideTotalScore; }
    public String getOverrideRecommendation() { return overrideRecommendation; }
    public void setOverrideRecommendation(String overrideRecommendation) { this.overrideRecommendation = overrideRecommendation; }
    public String getOverrideEvidence() { return overrideEvidence; }
    public void setOverrideEvidence(String overrideEvidence) { this.overrideEvidence = overrideEvidence; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
}
