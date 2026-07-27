package com.hr.screener.interview;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 面试变更日志（append-only）。
 *
 * <p>记录每次改期或取消，便于审计。action 类型：
 * <ul>
 *   <li>SCHEDULE — 首次安排</li>
 *   <li>RESCHEDULE — 改期</li>
 *   <li>CANCEL — 取消</li>
 *   <li>REOPEN — 重新开放</li>
 * </ul>
 */
@Entity
@Table(name = "hr_interview_change_log")
public class InterviewChangeLog extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "interview_id", nullable = false)
    private Long interviewId;

    /** SCHEDULE / RESCHEDULE / CANCEL / REOPEN */
    @Column(nullable = false, length = 20)
    private String action;

    @Column(name = "from_time")
    private LocalDateTime fromTime;

    @Column(name = "to_time")
    private LocalDateTime toTime;

    @Column(name = "from_location", length = 500)
    private String fromLocation;

    @Column(name = "to_location", length = 500)
    private String toLocation;

    @Column(length = 500)
    private String reason;

    @Column(name = "operated_by", nullable = false)
    private Long operatedBy;

    @Column(name = "operated_at", nullable = false)
    private LocalDateTime operatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getInterviewId() { return interviewId; }
    public void setInterviewId(Long interviewId) { this.interviewId = interviewId; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public LocalDateTime getFromTime() { return fromTime; }
    public void setFromTime(LocalDateTime fromTime) { this.fromTime = fromTime; }
    public LocalDateTime getToTime() { return toTime; }
    public void setToTime(LocalDateTime toTime) { this.toTime = toTime; }
    public String getFromLocation() { return fromLocation; }
    public void setFromLocation(String fromLocation) { this.fromLocation = fromLocation; }
    public String getToLocation() { return toLocation; }
    public void setToLocation(String toLocation) { this.toLocation = toLocation; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public Long getOperatedBy() { return operatedBy; }
    public void setOperatedBy(Long operatedBy) { this.operatedBy = operatedBy; }
    public LocalDateTime getOperatedAt() { return operatedAt; }
    public void setOperatedAt(LocalDateTime operatedAt) { this.operatedAt = operatedAt; }
}
