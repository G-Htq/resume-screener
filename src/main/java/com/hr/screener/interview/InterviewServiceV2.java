package com.hr.screener.interview;

import com.hr.screener.candidate.Candidate;
import com.hr.screener.candidate.CandidateRepository;
import com.hr.screener.candidate.CandidatePosition;
import com.hr.screener.candidate.CandidatePositionRepository;
import com.hr.screener.candidate.CandidateService;
import com.hr.screener.candidate.CandidateService.TransitionCommand;
import com.hr.screener.entity.Interview;
import com.hr.screener.repository.InterviewRepository;
import com.hr.screener.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 面试协同服务（V2）— 多面试官、改期/取消幂等、评价收齐后推进状态机。
 *
 * <p>核心能力：
 * <ul>
 *   <li>schedule：创建面试 + 多面试官 + 自动推进 SHORTLISTED -> INTERVIEW_PENDING -> INTERVIEW_SCHEDULED</li>
 *   <li>reschedule：改期（幂等：相同时间和地点直接返回，写入 change_log）</li>
 *   <li>cancel：取消（幂等：已取消直接返回，写入 change_log）</li>
 *   <li>submitEvaluation：提交评价（幂等：同 participant 重复提交为 update）</li>
 *   <li>allEvaluationsSubmitted：所有面试官评价收齐后推进 INTERVIEWING -> EVALUATION_PENDING</li>
 *   <li>decide：综合决策，推进 EVALUATION_PENDING -> INTERVIEW_PASSED / INTERVIEW_FAILED / NEXT_INTERVIEW_PENDING</li>
 * </ul>
 *
 * <p>钉钉待办通过 {@link #createDingtalkTodo(Interview, InterviewParticipant)} 模板方法，便于测试覆写。
 */
@Service
public class InterviewServiceV2 {

    private static final Logger log = LoggerFactory.getLogger(InterviewServiceV2.class);

    private final InterviewRepository interviews;
    private final InterviewParticipantRepository participants;
    private final InterviewEvaluationRepository evaluations;
    private final InterviewChangeLogRepository changeLogs;
    private final CandidateRepository candidates;
    private final CandidatePositionRepository candidatePositions;
    private final CandidateService candidateService;

    public InterviewServiceV2(InterviewRepository interviews,
                              InterviewParticipantRepository participants,
                              InterviewEvaluationRepository evaluations,
                              InterviewChangeLogRepository changeLogs,
                              CandidateRepository candidates,
                              CandidatePositionRepository candidatePositions,
                              CandidateService candidateService) {
        this.interviews = interviews;
        this.participants = participants;
        this.evaluations = evaluations;
        this.changeLogs = changeLogs;
        this.candidates = candidates;
        this.candidatePositions = candidatePositions;
        this.candidateService = candidateService;
    }

    /**
     * 安排面试。
     *
     * @param cmd 安排命令
     * @return 创建的面试
     */
    @Transactional
    public Interview schedule(ScheduleCommand cmd) {
        Long tenantId = requireTenant();

        // 校验 candidate_position 存在
        CandidatePosition cp = candidatePositions.findByIdAndTenantId(cmd.candidatePositionId(), tenantId)
                .orElseThrow(() -> new IllegalArgumentException("候选人岗位记录不存在: " + cmd.candidatePositionId()));

        Set<String> schedulableStages = Set.of(
                "SHORTLISTED", "INTERVIEW_PENDING", "NEXT_INTERVIEW_PENDING");
        if (!schedulableStages.contains(cp.getStage())) {
            throw new IllegalStateException("候选人当前阶段不允许安排面试: " + cp.getStage());
        }
        if (cmd.interviewTime() == null || !cmd.interviewTime().isAfter(LocalDateTime.now())) {
            throw new IllegalArgumentException("面试开始时间必须晚于当前时间");
        }

        Candidate candidate = candidates.findByIdAndTenantId(cp.getCandidateId(), tenantId)
                .orElseThrow(() -> new IllegalArgumentException("候选人不存在: " + cp.getCandidateId()));

        // 校验面试官列表
        if (cmd.interviewers() == null || cmd.interviewers().isEmpty()) {
            throw new IllegalArgumentException("至少需要一位面试官");
        }
        // 面试官 ID 不能重复
        Set<Long> uniqueIds = new HashSet<>(cmd.interviewers().stream()
                .map(InterviewerInfo::interviewerId).toList());
        if (uniqueIds.size() != cmd.interviewers().size()) {
            throw new IllegalArgumentException("面试官 ID 重复");
        }

        // 计算轮次：若该 candidate_position 已有面试，取 max(round_no) + 1
        List<Interview> existing = interviews.findByTenantIdAndCandidatePositionIdOrderByRoundNoDesc(
                tenantId, cmd.candidatePositionId());
        int roundNo = existing.isEmpty() ? 1 : existing.get(0).getRoundNo() + 1;

        // 创建面试主记录
        Interview iv = new Interview();
        iv.setCandidatePositionId(cmd.candidatePositionId());
        iv.setCandidateName(candidate.getFullName());
        iv.setInterviewRound("第" + roundNo + "面");
        iv.setRoundNo(roundNo);
        iv.setInterviewTime(cmd.interviewTime());
        iv.setLocation(cmd.location());
        iv.setInterviewType(cmd.interviewType() == null ? "ONSITE" : cmd.interviewType());
        iv.setMeetingLink(cmd.meetingLink());
        iv.setDurationMinutes(cmd.durationMinutes() == null ? 60 : cmd.durationMinutes());
        iv.setStatus("SCHEDULED");
        iv.setPositionId(cp.getPositionId());
        iv.setRequestId(cp.getRequestId());
        iv.setPostingId(cp.getPostingId());
        iv.setVersion(0);
        iv.setCreatedBy(cmd.operatedBy());
        iv = interviews.save(iv);

        // 创建参与者
        for (InterviewerInfo info : cmd.interviewers()) {
            InterviewParticipant p = new InterviewParticipant();
            p.setInterviewId(iv.getId());
            p.setInterviewerId(info.interviewerId());
            p.setInterviewerName(info.interviewerName());
            p.setRole(info.role() == null ? "SECONDARY" : info.role());
            p.setEvaluationStatus("PENDING");
            p.setVersion(0);
            participants.save(p);

            // 钉钉待办（失败不阻断主流程）
            try {
                createDingtalkTodo(iv, p);
            } catch (Exception e) {
                log.warn("钉钉待办创建失败，面试继续：interviewId={}, interviewerId={}, err={}",
                        iv.getId(), info.interviewerId(), e.getMessage());
            }
        }

        // 写变更日志
        writeLog(iv.getId(), "SCHEDULE", null, cmd.interviewTime(),
                null, cmd.location(), null, cmd.operatedBy());

        // 推进 candidate_position 状态机
        // SHORTLISTED -> INTERVIEW_PENDING -> INTERVIEW_SCHEDULED
        String currentStage = cp.getStage();
        if ("SHORTLISTED".equals(currentStage)) {
            candidateService.transition(cmd.candidatePositionId(),
                    new TransitionCommand("INTERVIEW_PENDING", "SCHEDULE_INTERVIEW", null, cmd.operatedBy()));
            candidateService.transition(cmd.candidatePositionId(),
                    new TransitionCommand("INTERVIEW_SCHEDULED", "SCHEDULE_INTERVIEW", null, cmd.operatedBy()));
        } else if ("INTERVIEW_PENDING".equals(currentStage) || "NEXT_INTERVIEW_PENDING".equals(currentStage)) {
            candidateService.transition(cmd.candidatePositionId(),
                    new TransitionCommand("INTERVIEW_SCHEDULED", "SCHEDULE_INTERVIEW", null, cmd.operatedBy()));
        }

        return iv;
    }

    /**
     * 改期（幂等：相同时间和地点直接返回）。
     */
    @Transactional
    public Interview reschedule(Long interviewId, RescheduleCommand cmd) {
        Long tenantId = requireTenant();
        Interview iv = interviews.findByIdAndTenantId(interviewId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("面试不存在: " + interviewId));

        if ("CANCELLED".equals(iv.getStatus())) {
            throw new IllegalStateException("已取消的面试不能改期");
        }

        // 幂等：时间和地点均未变则直接返回
        boolean timeUnchanged = Objects.equals(iv.getInterviewTime(), cmd.newTime());
        boolean locUnchanged = Objects.equals(iv.getLocation(), cmd.newLocation());
        if (timeUnchanged && locUnchanged) {
            log.info("改期幂等返回：interviewId={} 时间和地点均未变", interviewId);
            return iv;
        }

        LocalDateTime fromTime = iv.getInterviewTime();
        String fromLocation = iv.getLocation();

        iv.setInterviewTime(cmd.newTime());
        if (cmd.newLocation() != null) {
            iv.setLocation(cmd.newLocation());
        }
        if (cmd.newMeetingLink() != null) {
            iv.setMeetingLink(cmd.newMeetingLink());
        }
        iv.setVersion(iv.getVersion() + 1);
        interviews.save(iv);

        writeLog(iv.getId(), "RESCHEDULE", fromTime, cmd.newTime(),
                fromLocation, cmd.newLocation(), cmd.reason(), cmd.operatedBy());

        return iv;
    }

    /**
     * 取消（幂等：已取消直接返回）。
     */
    @Transactional
    public Interview cancel(Long interviewId, CancelCommand cmd) {
        Long tenantId = requireTenant();
        Interview iv = interviews.findByIdAndTenantId(interviewId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("面试不存在: " + interviewId));

        if ("CANCELLED".equals(iv.getStatus())) {
            log.info("取消幂等返回：interviewId={} 已取消", interviewId);
            return iv;
        }

        LocalDateTime fromTime = iv.getInterviewTime();
        String fromLocation = iv.getLocation();

        iv.setStatus("CANCELLED");
        iv.setCancelledReason(cmd.reason());
        iv.setCancelledAt(LocalDateTime.now());
        iv.setCancelledBy(cmd.operatedBy());
        iv.setVersion(iv.getVersion() + 1);
        interviews.save(iv);

        writeLog(iv.getId(), "CANCEL", fromTime, null,
                fromLocation, null, cmd.reason(), cmd.operatedBy());

        // 取消钉钉待办（失败不阻断主流程）
        List<InterviewParticipant> parts = participants.findByTenantIdAndInterviewId(tenantId, interviewId);
        for (InterviewParticipant p : parts) {
            try {
                cancelDingtalkTodo(iv, p);
            } catch (Exception e) {
                log.warn("钉钉待办取消失败：interviewId={}, participantId={}, err={}",
                        interviewId, p.getId(), e.getMessage());
            }
        }

        return iv;
    }

    /**
     * 提交评价（幂等：同 participant 重复提交为 update）。
     *
     * @return 创建或更新的评价
     */
    @Transactional
    public InterviewEvaluation submitEvaluation(Long interviewId, EvaluationCommand cmd) {
        Long tenantId = requireTenant();
        Interview iv = interviews.findByIdAndTenantId(interviewId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("面试不存在: " + interviewId));

        if ("CANCELLED".equals(iv.getStatus())) {
            throw new IllegalStateException("已取消的面试不能提交评价");
        }

        // 校验 participant 存在
        InterviewParticipant participant = participants
                .findByIdAndTenantId(cmd.participantId(), tenantId)
                .orElseThrow(() -> new IllegalArgumentException("参与者不存在: " + cmd.participantId()));

        if (!Objects.equals(participant.getInterviewId(), interviewId)) {
            throw new IllegalArgumentException("参与者不属于此面试");
        }

        // 校验决策类型
        if (!List.of("PASS", "FAIL", "PENDING").contains(cmd.decision())) {
            throw new IllegalArgumentException("不支持的决策类型: " + cmd.decision());
        }

        // 校验评分范围
        if (cmd.score() != null && (cmd.score() < 0 || cmd.score() > 100)) {
            throw new IllegalArgumentException("评分必须在 0-100 之间");
        }

        // 幂等：同 interview + 同 participant 已有评价则 update
        Optional<InterviewEvaluation> existing = evaluations
                .findByTenantIdAndInterviewIdAndParticipantId(tenantId, interviewId, cmd.participantId());

        InterviewEvaluation eval;
        LocalDateTime now = LocalDateTime.now();
        if (existing.isPresent()) {
            eval = existing.get();
            log.info("评价更新（幂等）：interviewId={}, participantId={}", interviewId, cmd.participantId());
        } else {
            eval = new InterviewEvaluation();
            eval.setInterviewId(interviewId);
            eval.setParticipantId(cmd.participantId());
            eval.setEvaluatorId(cmd.evaluatorId());
        }
        eval.setDecision(cmd.decision());
        eval.setScore(cmd.score());
        eval.setDimensionScores(cmd.dimensionScores());
        eval.setComment(cmd.comment());
        eval.setStrengths(cmd.strengths());
        eval.setConcerns(cmd.concerns());
        eval.setSubmittedAt(now);
        eval = evaluations.save(eval);

        // 更新 participant 评价状态
        participant.setEvaluationStatus("SUBMITTED");
        participant.setVersion(participant.getVersion() + 1);
        participants.save(participant);

        // 若所有 participant 都已提交，自动推进状态机
        if (allEvaluationsSubmitted(tenantId, interviewId)) {
            tryAutoAdvanceAfterEvaluations(tenantId, iv);
        }

        return eval;
    }

    /**
     * 综合决策：所有评价收齐后，HR 决定通过/失败/进入下一轮。
     */
    @Transactional
    public CandidatePosition decide(Long interviewId, DecideCommand cmd) {
        Long tenantId = requireTenant();
        Interview iv = interviews.findByIdAndTenantId(interviewId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("面试不存在: " + interviewId));

        if (!allEvaluationsSubmitted(tenantId, interviewId)) {
            throw new IllegalStateException("仍有面试官未提交评价，无法决策");
        }

        if (iv.getCandidatePositionId() == null) {
            throw new IllegalStateException("面试未关联 candidate_position，无法推进状态");
        }

        // 写面试结果摘要
        iv.setResult(cmd.decision());
        iv.setVersion(iv.getVersion() + 1);
        interviews.save(iv);

        // 推进状态机：EVALUATION_PENDING -> INTERVIEW_PASSED / INTERVIEW_FAILED / NEXT_INTERVIEW_PENDING
        String toStage = switch (cmd.decision()) {
            case "PASS" -> "INTERVIEW_PASSED";
            case "FAIL" -> "INTERVIEW_FAILED";
            case "NEXT_ROUND" -> "NEXT_INTERVIEW_PENDING";
            default -> throw new IllegalArgumentException("不支持的决策: " + cmd.decision());
        };

        return candidateService.transition(iv.getCandidatePositionId(),
                new TransitionCommand(toStage, "INTERVIEW_DECISION", cmd.reason(), cmd.operatedBy()));
    }

    /**
     * 列出某面试的所有参与者。
     */
    @Transactional(readOnly = true)
    public List<InterviewParticipant> listParticipants(Long interviewId) {
        Long tenantId = requireTenant();
        return participants.findByTenantIdAndInterviewId(tenantId, interviewId);
    }

    /**
     * 列出某面试的所有评价。
     */
    @Transactional(readOnly = true)
    public List<InterviewEvaluation> listEvaluations(Long interviewId) {
        Long tenantId = requireTenant();
        return evaluations.findByTenantIdAndInterviewId(tenantId, interviewId);
    }

    /**
     * 列出某面试的所有变更日志。
     */
    @Transactional(readOnly = true)
    public List<InterviewChangeLog> listChangeLogs(Long interviewId) {
        Long tenantId = requireTenant();
        return changeLogs.findByTenantIdAndInterviewId(tenantId, interviewId);
    }

    /**
     * 列出某 candidate_position 的所有面试。
     */
    @Transactional(readOnly = true)
    public List<Interview> listByCandidatePosition(Long candidatePositionId) {
        Long tenantId = requireTenant();
        return interviews.findByTenantIdAndCandidatePositionId(tenantId, candidatePositionId);
    }

    /**
     * 受控详情页：面试官只能查看自己参与的面试详情。
     */
    @Transactional(readOnly = true)
    public Optional<Interview> findForInterviewer(Long interviewId, Long interviewerId) {
        Long tenantId = requireTenant();
        Optional<Interview> iv = interviews.findByIdAndTenantId(interviewId, tenantId);
        if (iv.isEmpty()) return Optional.empty();
        // 校验该面试官是否为参与者
        return participants.findByTenantIdAndInterviewIdAndInterviewerId(tenantId, interviewId, interviewerId)
                .isPresent() ? iv : Optional.empty();
    }

    // ===== 内部方法 =====

    private boolean allEvaluationsSubmitted(Long tenantId, Long interviewId) {
        long total = participants.countByTenantIdAndInterviewId(tenantId, interviewId);
        long submitted = participants.countByTenantIdAndInterviewIdAndEvaluationStatus(
                tenantId, interviewId, "SUBMITTED");
        log.info("评价进度：interviewId={}, submitted={}, total={}", interviewId, submitted, total);
        return total > 0 && submitted == total;
    }

    private void tryAutoAdvanceAfterEvaluations(Long tenantId, Interview iv) {
        if (iv.getCandidatePositionId() == null) return;
        CandidatePosition cp = candidatePositions.findByIdAndTenantId(iv.getCandidatePositionId(), tenantId)
                .orElse(null);
        if (cp == null) return;
        // INTERVIEWING -> EVALUATION_PENDING
        if ("INTERVIEWING".equals(cp.getStage())) {
            try {
                candidateService.transition(iv.getCandidatePositionId(),
                        new TransitionCommand("EVALUATION_PENDING", "AUTO_AFTER_EVALUATIONS",
                                "所有评价已收齐", null));
            } catch (Exception e) {
                log.warn("自动推进到 EVALUATION_PENDING 失败：{}", e.getMessage());
            }
        }
    }

    private void writeLog(Long interviewId, String action,
                          LocalDateTime fromTime, LocalDateTime toTime,
                          String fromLocation, String toLocation,
                          Long operatedBy) {
        writeLog(interviewId, action, fromTime, toTime, fromLocation, toLocation, null, operatedBy);
    }

    private void writeLog(Long interviewId, String action,
                          LocalDateTime fromTime, LocalDateTime toTime,
                          String fromLocation, String toLocation,
                          String reason, Long operatedBy) {
        InterviewChangeLog logEntry = new InterviewChangeLog();
        logEntry.setInterviewId(interviewId);
        logEntry.setAction(action);
        logEntry.setFromTime(fromTime);
        logEntry.setToTime(toTime);
        logEntry.setFromLocation(fromLocation);
        logEntry.setToLocation(toLocation);
        logEntry.setReason(reason);
        logEntry.setOperatedBy(operatedBy == null ? 0L : operatedBy);
        logEntry.setOperatedAt(LocalDateTime.now());
        changeLogs.save(logEntry);
    }

    /**
     * 创建钉钉待办（可被测试覆写或生产实现注入）。
     * 默认实现：不创建，仅记录日志。
     */
    protected void createDingtalkTodo(Interview iv, InterviewParticipant participant) {
        log.info("（默认）跳过钉钉待办创建：interviewId={}, interviewerId={}",
                iv.getId(), participant.getInterviewerId());
    }

    /**
     * 取消钉钉待办（可被测试覆写）。
     */
    protected void cancelDingtalkTodo(Interview iv, InterviewParticipant participant) {
        log.info("（默认）跳过钉钉待办取消：interviewId={}, interviewerId={}",
                iv.getId(), participant.getInterviewerId());
    }

    private Long requireTenant() {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) throw new IllegalStateException("缺少租户上下文");
        return tenantId;
    }

    // ===== 命令对象 =====

    public record ScheduleCommand(
            Long candidatePositionId,
            LocalDateTime interviewTime,
            String location,
            String interviewType,
            String meetingLink,
            Integer durationMinutes,
            List<InterviewerInfo> interviewers,
            Long operatedBy) { }

    public record InterviewerInfo(
            Long interviewerId,
            String interviewerName,
            String role) { }

    public record RescheduleCommand(
            LocalDateTime newTime,
            String newLocation,
            String newMeetingLink,
            String reason,
            Long operatedBy) { }

    public record CancelCommand(
            String reason,
            Long operatedBy) { }

    public record EvaluationCommand(
            Long participantId,
            Long evaluatorId,
            String decision,
            Integer score,
            String dimensionScores,
            String comment,
            String strengths,
            String concerns) { }

    public record DecideCommand(
            String decision,        // PASS / FAIL / NEXT_ROUND
            String reason,
            Long operatedBy) { }
}
