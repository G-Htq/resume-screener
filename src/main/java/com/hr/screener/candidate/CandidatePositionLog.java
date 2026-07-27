package com.hr.screener.candidate;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 候选人-岗位状态转换日志（append-only）。
 *
 * <p>每次 CandidatePosition.stage 变更必须写入一条日志，记录前后状态、操作动作和操作人。
 */
@Entity
@Table(name = "hr_candidate_position_log")
public class CandidatePositionLog extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "candidate_position_id", nullable = false)
    private Long candidatePositionId;

    @Column(name = "from_stage", length = 30)
    private String fromStage;

    @Column(name = "to_stage", nullable = false, length = 30)
    private String toStage;

    /** SUBMIT/PARSE/SCREEN/INTERVIEW/OFFER/ONBOARD/REJECT/REOPEN... */
    @Column(length = 50)
    private String action;

    @Column(length = 500)
    private String reason;

    @Column(name = "operated_by")
    private Long operatedBy;

    @Column(name = "operated_at", nullable = false)
    private LocalDateTime operatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getCandidatePositionId() { return candidatePositionId; }
    public void setCandidatePositionId(Long candidatePositionId) { this.candidatePositionId = candidatePositionId; }
    public String getFromStage() { return fromStage; }
    public void setFromStage(String fromStage) { this.fromStage = fromStage; }
    public String getToStage() { return toStage; }
    public void setToStage(String toStage) { this.toStage = toStage; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public Long getOperatedBy() { return operatedBy; }
    public void setOperatedBy(Long operatedBy) { this.operatedBy = operatedBy; }
    public LocalDateTime getOperatedAt() { return operatedAt; }
    public void setOperatedAt(LocalDateTime operatedAt) { this.operatedAt = operatedAt; }
}
