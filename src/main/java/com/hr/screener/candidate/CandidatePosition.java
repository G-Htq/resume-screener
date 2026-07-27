package com.hr.screener.candidate;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 候选人-岗位投递关系。
 *
 * <p>一个候选人可投递多个岗位；同一需求下仅允许一条记录（唯一约束）。
 * 状态机由 CandidateService 控制，每次转换写入 CandidatePositionLog。
 *
 * <p>主状态 stage：
 * <pre>
 * RESUME_RECEIVED -> PARSING -> PARSED -> SCREENING -> SCREENED
 * -> MANUAL_REVIEW -> SHORTLISTED/SCREEN_REJECTED
 * -> INTERVIEW_PENDING -> INTERVIEW_SCHEDULED -> INTERVIEW_READY
 * -> INTERVIEWING -> EVALUATION_PENDING
 * -> INTERVIEW_PASSED/INTERVIEW_FAILED/NEXT_INTERVIEW_PENDING
 * -> OFFER_APPROVING -> OFFER_APPROVED -> OFFER_SENT
 * -> OFFER_ACCEPTED/OFFER_DECLINED/OFFER_EXPIRED
 * -> ONBOARDING -> HIRED/NO_SHOW
 * </pre>
 */
@Entity
@Table(name = "hr_candidate_position",
        uniqueConstraints = @UniqueConstraint(
                name = "hr_candidate_position_tenant_candidate_request_key",
                columnNames = {"tenant_id", "candidate_id", "request_id"}))
public class CandidatePosition extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "candidate_id", nullable = false)
    private Long candidateId;

    /** 关联的招聘需求 ID（可空，表示通用投递） */
    @Column(name = "request_id")
    private Long requestId;

    /** 关联的岗位发布 ID（可空） */
    @Column(name = "posting_id")
    private Long postingId;

    @Column(name = "position_id")
    private Long positionId;

    @Column(name = "position_name", nullable = false, length = 100)
    private String positionName;

    /** 本次投递使用的简历 ID（hr_resume_v2.id） */
    @Column(name = "resume_v2_id")
    private Long resumeV2Id;

    /** 旧表 resumes.id（双写过渡） */
    @Column(name = "legacy_resume_id")
    private Long legacyResumeId;

    /** 当前主状态 */
    @Column(nullable = false, length = 30)
    private String stage = "RESUME_RECEIVED";

    @Column(name = "is_rejected", nullable = false)
    private Boolean isRejected = false;

    @Column(name = "rejected_reason", length = 500)
    private String rejectedReason;

    @Column(name = "rejected_at")
    private LocalDateTime rejectedAt;

    @Column(name = "hired_at")
    private LocalDateTime hiredAt;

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
    public Long getRequestId() { return requestId; }
    public void setRequestId(Long requestId) { this.requestId = requestId; }
    public Long getPostingId() { return postingId; }
    public void setPostingId(Long postingId) { this.postingId = postingId; }
    public Long getPositionId() { return positionId; }
    public void setPositionId(Long positionId) { this.positionId = positionId; }
    public String getPositionName() { return positionName; }
    public void setPositionName(String positionName) { this.positionName = positionName; }
    public Long getResumeV2Id() { return resumeV2Id; }
    public void setResumeV2Id(Long resumeV2Id) { this.resumeV2Id = resumeV2Id; }
    public Long getLegacyResumeId() { return legacyResumeId; }
    public void setLegacyResumeId(Long legacyResumeId) { this.legacyResumeId = legacyResumeId; }
    public String getStage() { return stage; }
    public void setStage(String stage) { this.stage = stage; }
    public Boolean getIsRejected() { return isRejected; }
    public void setIsRejected(Boolean isRejected) { this.isRejected = isRejected; }
    public String getRejectedReason() { return rejectedReason; }
    public void setRejectedReason(String rejectedReason) { this.rejectedReason = rejectedReason; }
    public LocalDateTime getRejectedAt() { return rejectedAt; }
    public void setRejectedAt(LocalDateTime rejectedAt) { this.rejectedAt = rejectedAt; }
    public LocalDateTime getHiredAt() { return hiredAt; }
    public void setHiredAt(LocalDateTime hiredAt) { this.hiredAt = hiredAt; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }
    public Long getCreatedBy() { return createdBy; }
    public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }
}
