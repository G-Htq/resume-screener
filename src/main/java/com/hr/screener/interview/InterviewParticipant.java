package com.hr.screener.interview;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 面试参与者（多面试官）。
 *
 * <p>一个面试可有多位面试官，角色：PRIMARY / SECONDARY / OBSERVER。
 * 评价提交状态：PENDING / SUBMITTED。
 *
 * <p>唯一约束：(tenant_id, interview_id, interviewer_id) — 同一面试同一面试官唯一。
 */
@Entity
@Table(name = "hr_interview_participant",
        uniqueConstraints = @UniqueConstraint(
                name = "hr_interview_participant_tenant_interview_interviewer_key",
                columnNames = {"tenant_id", "interview_id", "interviewer_id"}))
public class InterviewParticipant extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "interview_id", nullable = false)
    private Long interviewId;

    @Column(name = "interviewer_id", nullable = false)
    private Long interviewerId;

    @Column(name = "interviewer_name", length = 100)
    private String interviewerName;

    /** PRIMARY / SECONDARY / OBSERVER */
    @Column(nullable = false, length = 20)
    private String role = "SECONDARY";

    /** PENDING / SUBMITTED */
    @Column(name = "evaluation_status", nullable = false, length = 20)
    private String evaluationStatus = "PENDING";

    /** 钉钉待办 ID（创建后回填） */
    @Column(name = "dingtalk_todo_id", length = 100)
    private String dingtalkTodoId;

    /** null=未确认 / true=确认 / false=拒绝 */
    private Boolean confirmed;

    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    @Column(nullable = false)
    private Integer version = 0;

    @Column(name = "lifecycle_status", nullable = false, length = 20)
    private String lifecycleStatus = "ACTIVE";

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getInterviewId() { return interviewId; }
    public void setInterviewId(Long interviewId) { this.interviewId = interviewId; }
    public Long getInterviewerId() { return interviewerId; }
    public void setInterviewerId(Long interviewerId) { this.interviewerId = interviewerId; }
    public String getInterviewerName() { return interviewerName; }
    public void setInterviewerName(String interviewerName) { this.interviewerName = interviewerName; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public String getEvaluationStatus() { return evaluationStatus; }
    public void setEvaluationStatus(String evaluationStatus) { this.evaluationStatus = evaluationStatus; }
    public String getDingtalkTodoId() { return dingtalkTodoId; }
    public void setDingtalkTodoId(String dingtalkTodoId) { this.dingtalkTodoId = dingtalkTodoId; }
    public Boolean getConfirmed() { return confirmed; }
    public void setConfirmed(Boolean confirmed) { this.confirmed = confirmed; }
    public LocalDateTime getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(LocalDateTime confirmedAt) { this.confirmedAt = confirmedAt; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }
}
