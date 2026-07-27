package com.hr.screener.interview;

import com.hr.screener.candidate.Candidate;
import com.hr.screener.candidate.CandidateRepository;
import com.hr.screener.candidate.CandidatePosition;
import com.hr.screener.candidate.CandidatePositionRepository;
import com.hr.screener.candidate.CandidateService;
import com.hr.screener.entity.Interview;
import com.hr.screener.repository.InterviewRepository;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 面试协同服务测试。
 *
 * <p>覆盖 E07 完成标准「改期/取消/评价幂等」：
 * <ul>
 *   <li>schedule：创建多面试官、自动推进状态机、轮次递增</li>
 *   <li>reschedule：改期幂等（相同时间和地点直接返回）、已取消不能改期</li>
 *   <li>cancel：取消幂等（已取消直接返回）</li>
 *   <li>submitEvaluation：评价幂等（同 participant 重复提交为 update）、非法决策/评分抛异常</li>
 *   <li>decide：所有评价收齐后才能决策、决策推进状态机</li>
 *   <li>受控详情页：面试官只能查看自己参与的面试</li>
 *   <li>跨租户隔离</li>
 * </ul>
 */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import({InterviewServiceV2.class, CandidateService.class})
class InterviewServiceV2Test {

    @Autowired
    private InterviewServiceV2 service;

    @Autowired
    private InterviewRepository interviews;

    @Autowired
    private InterviewParticipantRepository participants;

    @Autowired
    private InterviewEvaluationRepository evaluations;

    @Autowired
    private InterviewChangeLogRepository changeLogs;

    @Autowired
    private CandidatePositionRepository candidatePositions;

    @Autowired
    private CandidateRepository candidates;

    private Long candidatePositionId;
    private LocalDateTime baseTime;

    @BeforeEach
    void setup() {
        TenantContext.setTenantId(7L);
        Candidate candidate = new Candidate();
        candidate.setCandidateCode("C-001");
        candidate.setFullName("候选人张三");
        Long candidateId = candidates.save(candidate).getId();

        CandidatePosition cp = new CandidatePosition();
        cp.setCandidateId(candidateId);
        cp.setPositionId(10L);
        cp.setPositionName("Java 工程师");
        cp.setStage("SHORTLISTED");
        cp.setVersion(0);
        candidatePositionId = candidatePositions.save(cp).getId();
        baseTime = LocalDateTime.of(2026, 8, 1, 10, 0);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    // ===== schedule 测试 =====

    @Test
    void schedule_createsInterviewWithMultipleParticipants() {
        Interview iv = service.schedule(newSchedule(baseTime, "会议室 A",
                List.of(interviewer(100L, "张三", "PRIMARY"),
                        interviewer(101L, "李四", "SECONDARY"))));

        assertNotNull(iv.getId());
        assertEquals(1, iv.getRoundNo());
        assertEquals("SCHEDULED", iv.getStatus());
        assertEquals(2, participants.findByTenantIdAndInterviewId(7L, iv.getId()).size());
    }

    @Test
    void scheduleUsesCandidateFullNameInsteadOfPositionName() {
        Interview iv = service.schedule(newSchedule(baseTime, "会议室 A",
                List.of(interviewer(100L, "张三", "PRIMARY"))));

        assertEquals("候选人张三", iv.getCandidateName());
    }

    @Test
    void scheduleRejectsCandidateInInvalidStageBeforeCreatingInterview() {
        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        cp.setStage("SCREENED");
        candidatePositions.save(cp);

        assertThrows(IllegalStateException.class,
                () -> service.schedule(newSchedule(baseTime, "会议室 A",
                        List.of(interviewer(100L, "张三", "PRIMARY")))));
        assertTrue(interviews.findByTenantIdAndCandidatePositionIdOrderByRoundNoDesc(
                7L, candidatePositionId).isEmpty());
    }

    @Test
    void scheduleRejectsPastInterviewTime() {
        assertThrows(IllegalArgumentException.class,
                () -> service.schedule(newSchedule(LocalDateTime.now().minusMinutes(1), "会议室 A",
                        List.of(interviewer(100L, "张三", "PRIMARY")))));
    }

    @Test
    void schedule_advancesStageFromShortlistedToScheduled() {
        service.schedule(newSchedule(baseTime, "会议室 A",
                List.of(interviewer(100L, "张三", "PRIMARY"))));

        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        assertEquals("INTERVIEW_SCHEDULED", cp.getStage());
    }

    @Test
    void schedule_advancesStageFromInterviewPendingToScheduled() {
        // 模拟已经处于 INTERVIEW_PENDING
        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        cp.setStage("INTERVIEW_PENDING");
        candidatePositions.save(cp);

        service.schedule(newSchedule(baseTime, "会议室 A",
                List.of(interviewer(100L, "张三", "PRIMARY"))));
        CandidatePosition updated = candidatePositions.findById(candidatePositionId).orElseThrow();
        assertEquals("INTERVIEW_SCHEDULED", updated.getStage());
    }

    @Test
    void schedule_incrementsRoundNoForMultipleInterviews() {
        Interview iv1 = service.schedule(newSchedule(baseTime, "会议室 A",
                List.of(interviewer(100L, "张三", "PRIMARY"))));
        // 推进到下一轮 pending 状态
        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        cp.setStage("NEXT_INTERVIEW_PENDING");
        candidatePositions.save(cp);

        Interview iv2 = service.schedule(newSchedule(baseTime.plusDays(7), "会议室 B",
                List.of(interviewer(100L, "张三", "PRIMARY"))));

        assertEquals(1, iv1.getRoundNo());
        assertEquals(2, iv2.getRoundNo());
    }

    @Test
    void schedule_rejectsEmptyInterviewers() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.schedule(newSchedule(baseTime, "会议室 A", List.of())));
        assertTrue(ex.getMessage().contains("至少需要一位面试官"));
    }

    @Test
    void schedule_rejectsDuplicateInterviewerIds() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.schedule(newSchedule(baseTime, "会议室 A",
                        List.of(interviewer(100L, "张三", "PRIMARY"),
                                interviewer(100L, "张三重复", "SECONDARY")))));
        assertTrue(ex.getMessage().contains("面试官 ID 重复"));
    }

    @Test
    void schedule_rejectsMissingCandidatePosition() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.schedule(new InterviewServiceV2.ScheduleCommand(
                        99999L, baseTime, "会议室 A", "ONSITE", null, 60,
                        List.of(interviewer(100L, "张三", "PRIMARY")), 1L)));
        assertTrue(ex.getMessage().contains("候选人岗位记录不存在"));
    }

    @Test
    void schedule_writesChangeLog() {
        Interview iv = service.schedule(newSchedule(baseTime, "会议室 A",
                List.of(interviewer(100L, "张三", "PRIMARY"))));

        List<InterviewChangeLog> logs = changeLogs.findByTenantIdAndInterviewId(7L, iv.getId());
        assertEquals(1, logs.size());
        assertEquals("SCHEDULE", logs.get(0).getAction());
    }

    // ===== reschedule 测试 =====

    @Test
    void reschedule_updatesTimeAndLocation() {
        Interview iv = createScheduledInterview();
        LocalDateTime newTime = baseTime.plusDays(1);

        Interview updated = service.reschedule(iv.getId(),
                new InterviewServiceV2.RescheduleCommand(newTime, "会议室 B", null, "时间冲突", 1L));

        assertEquals(newTime, updated.getInterviewTime());
        assertEquals("会议室 B", updated.getLocation());
    }

    @Test
    void reschedule_idempotentWhenTimeAndLocationUnchanged() {
        Interview iv = createScheduledInterview();
        Integer originalVersion = iv.getVersion();

        Interview updated = service.reschedule(iv.getId(),
                new InterviewServiceV2.RescheduleCommand(baseTime, "会议室 A", null, null, 1L));

        assertEquals(originalVersion, updated.getVersion());
        // 不应写入 change log
        List<InterviewChangeLog> logs = changeLogs.findByTenantIdAndInterviewId(7L, iv.getId());
        assertEquals(1, logs.size()); // 仅初始 SCHEDULE 日志
    }

    @Test
    void reschedule_rejectsCancelledInterview() {
        Interview iv = createScheduledInterview();
        iv.setStatus("CANCELLED");
        interviews.save(iv);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.reschedule(iv.getId(),
                        new InterviewServiceV2.RescheduleCommand(baseTime.plusDays(1), "B", null, null, 1L)));
        assertTrue(ex.getMessage().contains("已取消的面试不能改期"));
    }

    @Test
    void reschedule_writesChangeLog() {
        Interview iv = createScheduledInterview();
        service.reschedule(iv.getId(),
                new InterviewServiceV2.RescheduleCommand(baseTime.plusDays(1), "B", null, "时间冲突", 1L));

        List<InterviewChangeLog> logs = changeLogs.findByTenantIdAndInterviewId(7L, iv.getId());
        assertEquals(2, logs.size());
        assertEquals("RESCHEDULE", logs.get(1).getAction());
        assertEquals(baseTime, logs.get(1).getFromTime());
        assertEquals(baseTime.plusDays(1), logs.get(1).getToTime());
    }

    // ===== cancel 测试 =====

    @Test
    void cancel_setsStatusAndReason() {
        Interview iv = createScheduledInterview();

        Interview cancelled = service.cancel(iv.getId(),
                new InterviewServiceV2.CancelCommand("候选人放弃", 1L));

        assertEquals("CANCELLED", cancelled.getStatus());
        assertEquals("候选人放弃", cancelled.getCancelledReason());
        assertNotNull(cancelled.getCancelledAt());
        assertEquals(1L, cancelled.getCancelledBy());
    }

    @Test
    void cancel_idempotentWhenAlreadyCancelled() {
        Interview iv = createScheduledInterview();
        service.cancel(iv.getId(), new InterviewServiceV2.CancelCommand("候选人放弃", 1L));
        Integer versionAfterFirstCancel = interviews.findById(iv.getId()).orElseThrow().getVersion();

        // 再次取消不应改变状态
        Interview second = service.cancel(iv.getId(),
                new InterviewServiceV2.CancelCommand("再次取消", 2L));

        assertEquals("CANCELLED", second.getStatus());
        assertEquals(versionAfterFirstCancel, second.getVersion());
        // 不应写入第二条 CANCEL 日志
        List<InterviewChangeLog> logs = changeLogs.findByTenantIdAndInterviewId(7L, iv.getId());
        assertEquals(2, logs.size()); // SCHEDULE + CANCEL 各一条
    }

    @Test
    void cancel_writesChangeLog() {
        Interview iv = createScheduledInterview();
        service.cancel(iv.getId(), new InterviewServiceV2.CancelCommand("候选人放弃", 1L));

        List<InterviewChangeLog> logs = changeLogs.findByTenantIdAndInterviewId(7L, iv.getId());
        assertEquals(2, logs.size());
        assertEquals("CANCEL", logs.get(1).getAction());
    }

    // ===== submitEvaluation 测试 =====

    @Test
    void submitEvaluation_createsNewEvaluation() {
        Interview iv = createScheduledInterview();
        Long participantId = participants.findByTenantIdAndInterviewId(7L, iv.getId()).get(0).getId();

        InterviewEvaluation eval = service.submitEvaluation(iv.getId(),
                new InterviewServiceV2.EvaluationCommand(participantId, 100L, "PASS", 85,
                        null, "技术扎实", "Java 经验丰富", "无管理经验"));

        assertNotNull(eval.getId());
        assertEquals("PASS", eval.getDecision());
        assertEquals(85, eval.getScore());
        assertEquals("技术扎实", eval.getComment());
        assertNotNull(eval.getSubmittedAt());

        // participant 状态应更新为 SUBMITTED
        InterviewParticipant p = participants.findById(participantId).orElseThrow();
        assertEquals("SUBMITTED", p.getEvaluationStatus());
    }

    @Test
    void submitEvaluation_idempotentUpdatesExistingRecord() {
        Interview iv = createScheduledInterview();
        Long participantId = participants.findByTenantIdAndInterviewId(7L, iv.getId()).get(0).getId();

        // 第一次提交
        InterviewEvaluation eval1 = service.submitEvaluation(iv.getId(),
                new InterviewServiceV2.EvaluationCommand(participantId, 100L, "PENDING", 70,
                        null, "待定", null, null));

        // 第二次提交（同 participant）
        InterviewEvaluation eval2 = service.submitEvaluation(iv.getId(),
                new InterviewServiceV2.EvaluationCommand(participantId, 100L, "PASS", 85,
                        null, "通过", "经验丰富", null));

        // 应是 update，不创建新记录
        assertEquals(eval1.getId(), eval2.getId());
        assertEquals("PASS", eval2.getDecision());
        assertEquals(85, eval2.getScore());
        assertEquals("通过", eval2.getComment());
        assertEquals(1, evaluations.findByTenantIdAndInterviewId(7L, iv.getId()).size());
    }

    @Test
    void submitEvaluation_rejectsInvalidDecision() {
        Interview iv = createScheduledInterview();
        Long participantId = participants.findByTenantIdAndInterviewId(7L, iv.getId()).get(0).getId();

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.submitEvaluation(iv.getId(),
                        new InterviewServiceV2.EvaluationCommand(participantId, 100L, "APPROVE",
                                80, null, null, null, null)));
        assertTrue(ex.getMessage().contains("不支持的决策类型"));
    }

    @Test
    void submitEvaluation_rejectsScoreOutOfRange() {
        Interview iv = createScheduledInterview();
        Long participantId = participants.findByTenantIdAndInterviewId(7L, iv.getId()).get(0).getId();

        assertThrows(IllegalArgumentException.class,
                () -> service.submitEvaluation(iv.getId(),
                        new InterviewServiceV2.EvaluationCommand(participantId, 100L, "PASS",
                                150, null, null, null, null)));
        assertThrows(IllegalArgumentException.class,
                () -> service.submitEvaluation(iv.getId(),
                        new InterviewServiceV2.EvaluationCommand(participantId, 100L, "PASS",
                                -1, null, null, null, null)));
    }

    @Test
    void submitEvaluation_rejectsCancelledInterview() {
        Interview iv = createScheduledInterview();
        iv.setStatus("CANCELLED");
        interviews.save(iv);
        Long participantId = participants.findByTenantIdAndInterviewId(7L, iv.getId()).get(0).getId();

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.submitEvaluation(iv.getId(),
                        new InterviewServiceV2.EvaluationCommand(participantId, 100L, "PASS",
                                80, null, null, null, null)));
        assertTrue(ex.getMessage().contains("已取消的面试不能提交评价"));
    }

    @Test
    void submitEvaluation_rejectsParticipantFromOtherInterview() {
        Interview iv1 = createScheduledInterview();
        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        cp.setStage("NEXT_INTERVIEW_PENDING");
        candidatePositions.save(cp);
        Interview iv2 = service.schedule(new InterviewServiceV2.ScheduleCommand(
                candidatePositionId, baseTime.plusDays(7), "会议室 B", "ONSITE", null, 60,
                List.of(interviewer(200L, "王五", "PRIMARY")), 1L));
        Long iv1ParticipantId = participants.findByTenantIdAndInterviewId(7L, iv1.getId()).get(0).getId();

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.submitEvaluation(iv2.getId(),
                        new InterviewServiceV2.EvaluationCommand(iv1ParticipantId, 100L, "PASS",
                                80, null, null, null, null)));
        assertTrue(ex.getMessage().contains("参与者不属于此面试"));
    }

    @Test
    void submitEvaluation_autoAdvancesToEvaluationPendingWhenAllSubmitted() {
        Interview iv = service.schedule(newSchedule(baseTime, "A",
                List.of(interviewer(100L, "张三", "PRIMARY"),
                        interviewer(101L, "李四", "SECONDARY"))));
        Long p1Id = participants.findByTenantIdAndInterviewId(7L, iv.getId()).get(0).getId();
        Long p2Id = participants.findByTenantIdAndInterviewId(7L, iv.getId()).get(1).getId();

        // 推进到 INTERVIEWING 状态
        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        cp.setStage("INTERVIEWING");
        candidatePositions.save(cp);

        // 第一个评价提交，不应自动推进
        service.submitEvaluation(iv.getId(),
                new InterviewServiceV2.EvaluationCommand(p1Id, 100L, "PASS", 80, null, null, null, null));
        assertEquals("INTERVIEWING",
                candidatePositions.findById(candidatePositionId).orElseThrow().getStage());

        // 第二个评价提交，应自动推进到 EVALUATION_PENDING
        service.submitEvaluation(iv.getId(),
                new InterviewServiceV2.EvaluationCommand(p2Id, 101L, "PASS", 85, null, null, null, null));
        assertEquals("EVALUATION_PENDING",
                candidatePositions.findById(candidatePositionId).orElseThrow().getStage());
    }

    // ===== decide 测试 =====

    @Test
    void decide_rejectsWhenNotAllEvaluationsSubmitted() {
        Interview iv = createScheduledInterview(); // 单面试官，未提交评价

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.decide(iv.getId(),
                        new InterviewServiceV2.DecideCommand("PASS", "通过", 1L)));
        assertTrue(ex.getMessage().contains("仍有面试官未提交评价"));
    }

    @Test
    void decide_passAdvancesToInterviewPassed() {
        Interview iv = createScheduledInterview();
        Long participantId = participants.findByTenantIdAndInterviewId(7L, iv.getId()).get(0).getId();
        service.submitEvaluation(iv.getId(),
                new InterviewServiceV2.EvaluationCommand(participantId, 100L, "PASS", 85, null, null, null, null));

        // 推进到 EVALUATION_PENDING
        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        cp.setStage("EVALUATION_PENDING");
        candidatePositions.save(cp);

        service.decide(iv.getId(), new InterviewServiceV2.DecideCommand("PASS", "通过", 1L));

        assertEquals("INTERVIEW_PASSED",
                candidatePositions.findById(candidatePositionId).orElseThrow().getStage());
        assertEquals("PASS", interviews.findById(iv.getId()).orElseThrow().getResult());
    }

    @Test
    void decide_failAdvancesToInterviewFailed() {
        Interview iv = createScheduledInterview();
        Long participantId = participants.findByTenantIdAndInterviewId(7L, iv.getId()).get(0).getId();
        service.submitEvaluation(iv.getId(),
                new InterviewServiceV2.EvaluationCommand(participantId, 100L, "FAIL", 50, null, null, null, null));

        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        cp.setStage("EVALUATION_PENDING");
        candidatePositions.save(cp);

        service.decide(iv.getId(), new InterviewServiceV2.DecideCommand("FAIL", "不通过", 1L));
        assertEquals("INTERVIEW_FAILED",
                candidatePositions.findById(candidatePositionId).orElseThrow().getStage());
    }

    @Test
    void decide_nextRoundAdvancesToNextInterviewPending() {
        Interview iv = createScheduledInterview();
        Long participantId = participants.findByTenantIdAndInterviewId(7L, iv.getId()).get(0).getId();
        service.submitEvaluation(iv.getId(),
                new InterviewServiceV2.EvaluationCommand(participantId, 100L, "PENDING", 70, null, null, null, null));

        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        cp.setStage("EVALUATION_PENDING");
        candidatePositions.save(cp);

        service.decide(iv.getId(), new InterviewServiceV2.DecideCommand("NEXT_ROUND", "进入下一轮", 1L));
        assertEquals("NEXT_INTERVIEW_PENDING",
                candidatePositions.findById(candidatePositionId).orElseThrow().getStage());
    }

    @Test
    void decide_rejectsInvalidDecision() {
        Interview iv = createScheduledInterview();
        Long participantId = participants.findByTenantIdAndInterviewId(7L, iv.getId()).get(0).getId();
        service.submitEvaluation(iv.getId(),
                new InterviewServiceV2.EvaluationCommand(participantId, 100L, "PASS", 85, null, null, null, null));

        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        cp.setStage("EVALUATION_PENDING");
        candidatePositions.save(cp);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.decide(iv.getId(),
                        new InterviewServiceV2.DecideCommand("APPROVE", null, 1L)));
        assertTrue(ex.getMessage().contains("不支持的决策"));
    }

    // ===== 受控详情页测试 =====

    @Test
    void findForInterviewer_returnsInterviewForParticipant() {
        Interview iv = createScheduledInterview();

        Optional<Interview> found = service.findForInterviewer(iv.getId(), 100L);
        assertTrue(found.isPresent());
        assertEquals(iv.getId(), found.get().getId());
    }

    @Test
    void findForInterviewer_returnsEmptyForNonParticipant() {
        Interview iv = createScheduledInterview();

        Optional<Interview> found = service.findForInterviewer(iv.getId(), 999L);
        assertTrue(found.isEmpty());
    }

    // ===== 跨租户隔离测试 =====

    @Test
    void crossTenantIsolation_rescheduleThrowsForOtherTenant() {
        Interview iv = createScheduledInterview();
        TenantContext.setTenantId(8L);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.reschedule(iv.getId(),
                        new InterviewServiceV2.RescheduleCommand(baseTime.plusDays(1), "B", null, null, 1L)));
        assertTrue(ex.getMessage().contains("面试不存在"));
    }

    @Test
    void crossTenantIsolation_cancelThrowsForOtherTenant() {
        Interview iv = createScheduledInterview();
        TenantContext.setTenantId(8L);

        assertThrows(IllegalArgumentException.class,
                () -> service.cancel(iv.getId(), new InterviewServiceV2.CancelCommand("x", 1L)));
    }

    // ===== 辅助方法 =====

    private InterviewServiceV2.ScheduleCommand newSchedule(LocalDateTime time, String location,
                                                            List<InterviewServiceV2.InterviewerInfo> interviewers) {
        return new InterviewServiceV2.ScheduleCommand(
                candidatePositionId, time, location, "ONSITE", null, 60, interviewers, 1L);
    }

    private InterviewServiceV2.InterviewerInfo interviewer(Long id, String name, String role) {
        return new InterviewServiceV2.InterviewerInfo(id, name, role);
    }

    private Interview createScheduledInterview() {
        return service.schedule(newSchedule(baseTime, "会议室 A",
                List.of(interviewer(100L, "张三", "PRIMARY"))));
    }
}
