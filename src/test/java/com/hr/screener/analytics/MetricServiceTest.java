package com.hr.screener.analytics;

import com.hr.screener.candidate.CandidatePosition;
import com.hr.screener.candidate.CandidatePositionRepository;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 指标服务测试（E10）。
 *
 * <p>覆盖：
 * <ul>
 *   <li>事件写入幂等：同 eventKey 不重复</li>
 *   <li>漏斗聚合：按 stage 统计 ACTIVE 候选人岗位</li>
 *   <li>效率指标公式：转化率、面试率、Offer 率、入职率、拒绝率</li>
 *   <li>跨租户隔离：A 租户数据对 B 租户不可见</li>
 *   <li>事件聚合查询：按 eventType / dimensionKey 分组</li>
 * </ul>
 */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import(MetricService.class)
class MetricServiceTest {

    @Autowired private MetricService metricService;
    @Autowired private MetricEventRepository events;
    @Autowired private CandidatePositionRepository candidatePositions;

    @BeforeEach
    void setup() {
        TenantContext.setTenantId(7L);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    // ===== 事件写入幂等 =====

    @Test
    void recordEvent_isIdempotentForSameEventKey() {
        MetricService.RecordEventCommand cmd = new MetricService.RecordEventCommand(
                "cp:1:STAGE_CHANGED", "STAGE_CHANGED", "stage_change",
                1.0, "department_id:3", "技术研发部",
                100L, "trace-001", LocalDateTime.now());

        MetricEvent first = metricService.recordEvent(cmd);
        MetricEvent second = metricService.recordEvent(cmd);

        assertEquals(first.getId(), second.getId());
        assertEquals(1, events.count());
    }

    @Test
    void recordEvent_differentEventKeysCreateSeparateRecords() {
        metricService.recordEvent(new MetricService.RecordEventCommand(
                "cp:1:STAGE_CHANGED", "STAGE_CHANGED", "stage_change",
                1.0, null, null, 1L, null, LocalDateTime.now()));
        metricService.recordEvent(new MetricService.RecordEventCommand(
                "cp:2:STAGE_CHANGED", "STAGE_CHANGED", "stage_change",
                1.0, null, null, 2L, null, LocalDateTime.now()));

        assertEquals(2, events.count());
    }

    @Test
    void recordEvent_defaultMetricValueIsOne() {
        MetricEvent e = metricService.recordEvent(new MetricService.RecordEventCommand(
                "cp:1:APPLIED", "CANDIDATE_APPLIED", "candidate_applied",
                null, null, null, 1L, null, null));

        assertEquals(1.0, e.getMetricValue());
        assertNotNull(e.getOccurredAt());
    }

    // ===== 漏斗聚合 =====

    @Test
    void funnel_countsActivePositionsByStage() {
        createCp("RESUME_RECEIVED");
        createCp("RESUME_RECEIVED");
        createCp("SCREENED");
        createCp("INTERVIEWING");
        createCp("HIRED");

        List<Map<String, Object>> funnel = metricService.funnel();

        // 主漏斗应包含 RESUME_RECEIVED、SCREENED、INTERVIEW_PENDING、INTERVIEWING、INTERVIEW_PASSED、HIRED 等阶段
        Map<String, Object> resumeRow = findStage(funnel, "RESUME_RECEIVED");
        assertEquals(2L, resumeRow.get("count"));

        Map<String, Object> screenedRow = findStage(funnel, "SCREENED");
        assertEquals(1L, screenedRow.get("count"));

        Map<String, Object> interviewingRow = findStage(funnel, "INTERVIEWING");
        assertEquals(1L, interviewingRow.get("count"));

        Map<String, Object> hiredRow = findStage(funnel, "HIRED");
        assertEquals(1L, hiredRow.get("count"));
    }

    @Test
    void funnel_excludesDeletedPositions() {
        CandidatePosition active = createCp("SCREENED");
        CandidatePosition deleted = createCp("SCREENED");
        deleted.setLifecycleStatus("DELETED");
        candidatePositions.save(deleted);

        List<Map<String, Object>> funnel = metricService.funnel();
        Map<String, Object> row = findStage(funnel, "SCREENED");
        assertEquals(1L, row.get("count"));
    }

    @Test
    void fullFunnel_includesAllStages() {
        createCp("SCREEN_REJECTED");
        createCp("NO_SHOW");

        List<Map<String, Object>> full = metricService.fullFunnel();
        // 完整漏斗应包含 SCREEN_REJECTED 和 NO_SHOW 等终态
        assertNotNull(findStage(full, "SCREEN_REJECTED"));
        assertNotNull(findStage(full, "NO_SHOW"));
    }

    // ===== 效率指标公式 =====

    @Test
    void efficiency_calculatesRatesCorrectly() {
        // 构造数据：5 个候选人投递，3 个进入筛选后阶段，2 个面试，1 个 offer，1 个入职
        createCp("RESUME_RECEIVED");  // 仅投递
        createCp("RESUME_RECEIVED");  // 仅投递
        createCp("SCREENED");         // 筛选通过
        createCp("INTERVIEWING");     // 面试中
        createCp("HIRED");            // 已入职

        Map<String, Object> eff = metricService.efficiency();

        assertEquals(5L, eff.get("total_applied"));
        assertEquals(3L, eff.get("screened"));
        assertEquals(2L, eff.get("interviewed"));
        assertEquals(1L, eff.get("hired"));

        // overall_hire_rate = 1/5 = 20.00
        assertEquals(20.0, (double) eff.get("overall_hire_rate"), 0.001);
    }

    @Test
    void efficiency_zeroDenominatorReturnsZeroRate() {
        // 无数据场景，所有比率应为 0
        Map<String, Object> eff = metricService.efficiency();
        assertEquals(0L, eff.get("total_applied"));
        assertEquals(0.0, (double) eff.get("overall_hire_rate"), 0.001);
        assertEquals(0.0, (double) eff.get("interview_to_offer_rate"), 0.001);
    }

    @Test
    void efficiency_countsRejectedSeparately() {
        CandidatePosition rejected = createCp("SCREEN_REJECTED");
        rejected.setIsRejected(true);
        candidatePositions.save(rejected);

        Map<String, Object> eff = metricService.efficiency();
        assertEquals(1L, eff.get("rejected"));
        // SCREEN_REJECTED 不属于"已筛选通过"，但 isRejected=true 应计入拒绝
    }

    // ===== 跨租户隔离 =====

    @Test
    void crossTenant_isolation_eventRecording() {
        metricService.recordEvent(new MetricService.RecordEventCommand(
                "cp:1:APPLIED", "CANDIDATE_APPLIED", "candidate_applied",
                1.0, null, null, 1L, null, LocalDateTime.now()));

        // 切换到 B 租户
        TenantContext.setTenantId(8L);
        metricService.recordEvent(new MetricService.RecordEventCommand(
                "cp:1:APPLIED", "CANDIDATE_APPLIED", "candidate_applied",
                1.0, null, null, 1L, null, LocalDateTime.now()));

        // 同 eventKey 在不同租户下应各有一条记录
        assertEquals(2, events.count());

        // 切回 A 租户，只能看到自己的事件
        TenantContext.setTenantId(7L);
        List<MetricEvent> list = metricService.eventsByType("CANDIDATE_APPLIED");
        assertEquals(1, list.size());
        assertEquals(7L, list.get(0).getTenantId());
    }

    @Test
    void crossTenant_isolation_funnel() {
        createCp("RESUME_RECEIVED");
        createCp("SCREENED");

        // 切换到 B 租户，应该是空数据
        TenantContext.setTenantId(8L);
        List<Map<String, Object>> funnelB = metricService.funnel();
        Map<String, Object> resumeRowB = findStage(funnelB, "RESUME_RECEIVED");
        assertEquals(0L, resumeRowB.get("count"));

        // 切回 A 租户，应有数据
        TenantContext.setTenantId(7L);
        List<Map<String, Object>> funnelA = metricService.funnel();
        assertEquals(1L, findStage(funnelA, "RESUME_RECEIVED").get("count"));
        assertEquals(1L, findStage(funnelA, "SCREENED").get("count"));
    }

    // ===== 事件聚合 =====

    @Test
    void aggregateEventsByType_groupsCorrectly() {
        LocalDateTime now = LocalDateTime.now();
        metricService.recordEvent(new MetricService.RecordEventCommand(
                "k1", "STAGE_CHANGED", "stage_change",
                1.0, null, null, 1L, null, now));
        metricService.recordEvent(new MetricService.RecordEventCommand(
                "k2", "STAGE_CHANGED", "stage_change",
                1.0, null, null, 2L, null, now));
        metricService.recordEvent(new MetricService.RecordEventCommand(
                "k3", "OFFER_SENT", "offer_sent",
                1.0, null, null, 3L, null, now));

        List<Map<String, Object>> result = metricService.aggregateEventsByType(
                now.minusMinutes(1), now.plusMinutes(1));

        assertEquals(2, result.size());
        Map<String, Object> stageRow = result.stream()
                .filter(m -> "STAGE_CHANGED".equals(m.get("event_type")))
                .findFirst().orElseThrow();
        assertEquals(2L, stageRow.get("count"));
        assertEquals(2.0, (double) stageRow.get("sum_value"), 0.001);
    }

    @Test
    void aggregateEventsByDimension_groupsCorrectly() {
        LocalDateTime now = LocalDateTime.now();
        metricService.recordEvent(new MetricService.RecordEventCommand(
                "k1", "STAGE_CHANGED", "stage_change",
                1.0, "department_id:3", "研发部", 1L, null, now));
        metricService.recordEvent(new MetricService.RecordEventCommand(
                "k2", "STAGE_CHANGED", "stage_change",
                1.0, "department_id:3", "研发部", 2L, null, now));
        metricService.recordEvent(new MetricService.RecordEventCommand(
                "k3", "STAGE_CHANGED", "stage_change",
                1.0, "department_id:4", "市场部", 3L, null, now));

        List<Map<String, Object>> result = metricService.aggregateEventsByDimension(
                "stage_change", now.minusMinutes(1), now.plusMinutes(1));

        assertEquals(2, result.size());
    }

    // ===== 辅助方法 =====

    private CandidatePosition createCp(String stage) {
        CandidatePosition cp = new CandidatePosition();
        cp.setCandidateId(System.nanoTime());  // 保证唯一
        cp.setPositionName("Java 工程师");
        cp.setStage(stage);
        cp.setVersion(0);
        return candidatePositions.save(cp);
    }

    private Map<String, Object> findStage(List<Map<String, Object>> funnel, String stage) {
        return funnel.stream()
                .filter(m -> stage.equals(m.get("stage")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("stage not found: " + stage));
    }
}
