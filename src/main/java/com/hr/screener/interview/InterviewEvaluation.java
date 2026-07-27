package com.hr.screener.interview;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 面试评价（幂等 + 可更新）。
 *
 * <p>幂等键：(tenant_id, interview_id, participant_id)
 * 同一面试官对同一面试重复提交则 update（不创建新记录），保留最新评价。
 *
 * <p>评价决策：PASS / FAIL / PENDING
 */
@Entity
@Table(name = "hr_interview_evaluation",
        uniqueConstraints = @UniqueConstraint(
                name = "hr_interview_eval_tenant_interview_participant_key",
                columnNames = {"tenant_id", "interview_id", "participant_id"}))
public class InterviewEvaluation extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "interview_id", nullable = false)
    private Long interviewId;

    @Column(name = "participant_id", nullable = false)
    private Long participantId;

    @Column(name = "evaluator_id", nullable = false)
    private Long evaluatorId;

    /** PASS / FAIL / PENDING */
    @Column(nullable = false, length = 20)
    private String decision = "PENDING";

    /** 评分 0-100 */
    private Integer score;

    /** 分项评分 JSON */
    @Column(name = "dimension_scores", columnDefinition = "TEXT")
    private String dimensionScores;

    @Column(columnDefinition = "TEXT")
    private String comment;

    @Column(length = 2000)
    private String strengths;

    @Column(length = 2000)
    private String concerns;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getInterviewId() { return interviewId; }
    public void setInterviewId(Long interviewId) { this.interviewId = interviewId; }
    public Long getParticipantId() { return participantId; }
    public void setParticipantId(Long participantId) { this.participantId = participantId; }
    public Long getEvaluatorId() { return evaluatorId; }
    public void setEvaluatorId(Long evaluatorId) { this.evaluatorId = evaluatorId; }
    public String getDecision() { return decision; }
    public void setDecision(String decision) { this.decision = decision; }
    public Integer getScore() { return score; }
    public void setScore(Integer score) { this.score = score; }
    public String getDimensionScores() { return dimensionScores; }
    public void setDimensionScores(String dimensionScores) { this.dimensionScores = dimensionScores; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
    public String getStrengths() { return strengths; }
    public void setStrengths(String strengths) { this.strengths = strengths; }
    public String getConcerns() { return concerns; }
    public void setConcerns(String concerns) { this.concerns = concerns; }
    public LocalDateTime getSubmittedAt() { return submittedAt; }
    public void setSubmittedAt(LocalDateTime submittedAt) { this.submittedAt = submittedAt; }
}
