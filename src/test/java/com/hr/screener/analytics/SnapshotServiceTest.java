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

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 快照服务测试（E10）。
 *
 * <p>覆盖：
 * <ul>
 *   <li>快照幂等：同日重复生成不产生重复记录，值被更新</li>
 *   <li>快照值与实时指标对账一致</li>
 *   <li>历史趋势查询：按时间升序返回</li>
 *   <li>backfill 跨日期范围补生成</li>
 *   <li>跨租户隔离</li>
 *   <li>多指标趋势对比</li>
 * </ul>
 */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import({MetricService.class, SnapshotService.class})
class SnapshotServiceTest {

    @Autowired private SnapshotService snapshotService;
    @Autowired private MetricService metricService;
    @Autowired private MetricSnapshotRepository snapshots;
    @Autowired private CandidatePositionRepository candidatePositions;

    @BeforeEach
    void setup() {
        TenantContext.setTenantId(7L);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    // ===== 幂等性 =====

    @Test
    void generateDailySnapshot_isIdempotent() {
        createCp("RESUME_RECEIVED");
        createCp("SCREENED");

        LocalDate date = LocalDate.of(2026, 7, 25);
        int firstRun = snapshotService.generateDailySnapshot(date);
        int secondRun = snapshotService.generateDailySnapshot(date);

        // 两次运行都返回写入条数（第二次为覆盖更新）
        assertTrue(firstRun > 0);
        assertEquals(firstRun, secondRun);

        // 数据库中只有 firstRun 条快照记录（不会重复）
        List<MetricSnapshot> daily = snapshotService.dailyAt(date);
        assertEquals(firstRun, daily.size());
    }

    @Test
    void generateDailySnapshot_updatesValueOnRerun() {
        createCp("RESUME_RECEIVED");
        LocalDate date = LocalDate.of(2026, 7, 25);

        snapshotService.generateDailySnapshot(date);
        List<MetricSnapshot> firstSnap = snapshotService.trend(
                SnapshotService.METRIC_TOTAL_APPLIED, "DAILY", null);
        assertEquals(1, firstSnap.size());
        double firstValue = firstSnap.get(0).getMetricValue();
        assertEquals(1.0, firstValue, 0.001);

        // 新增候选人后重新生成
        createCp("RESUME_RECEIVED");
        snapshotService.generateDailySnapshot(date);

        List<MetricSnapshot> secondSnap = snapshotService.trend(
                SnapshotService.METRIC_TOTAL_APPLIED, "DAILY", null);
        assertEquals(1, secondSnap.size());
        assertEquals(2.0, secondSnap.get(0).getMetricValue(), 0.001);
    }

    // ===== 对账一致性 =====

    @Test
    void snapshot_matchesRealtimeMetric() {
        createCp("RESUME_RECEIVED");
        createCp("SCREENED");
        createCp("INTERVIEWING");
        createCp("HIRED");

        LocalDate date = LocalDate.now();
        snapshotService.generateDailySnapshot(date);

        Map<String, Object> eff = metricService.efficiency();

        List<MetricSnapshot> totalSnap = snapshotService.trend(
                SnapshotService.METRIC_TOTAL_APPLIED, "DAILY", null);
        assertEquals((long) eff.get("total_applied"), totalSnap.get(0).getMetricValue(), 0.001);

        List<MetricSnapshot> hiredSnap = snapshotService.trend(
                SnapshotService.METRIC_HIRED, "DAILY", null);
        assertEquals((long) eff.get("hired"), hiredSnap.get(0).getMetricValue(), 0.001);
    }

    // ===== 历史趋势 =====

    @Test
    void trend_returnsSnapshotsInDateAscendingOrder() {
        createCp("RESUME_RECEIVED");

        snapshotService.generateDailySnapshot(LocalDate.of(2026, 7, 23));
        snapshotService.generateDailySnapshot(LocalDate.of(2026, 7, 22));
        snapshotService.generateDailySnapshot(LocalDate.of(2026, 7, 24));

        List<MetricSnapshot> trend = snapshotService.trend(
                SnapshotService.METRIC_TOTAL_APPLIED, "DAILY", null);

        assertEquals(3, trend.size());
        assertEquals(LocalDate.of(2026, 7, 22), trend.get(0).getSnapshotDate());
        assertEquals(LocalDate.of(2026, 7, 23), trend.get(1).getSnapshotDate());
        assertEquals(LocalDate.of(2026, 7, 24), trend.get(2).getSnapshotDate());
    }

    @Test
    void dailyBetween_returnsRangeOnly() {
        createCp("RESUME_RECEIVED");

        snapshotService.generateDailySnapshot(LocalDate.of(2026, 7, 20));
        snapshotService.generateDailySnapshot(LocalDate.of(2026, 7, 22));
        snapshotService.generateDailySnapshot(LocalDate.of(2026, 7, 24));
        snapshotService.generateDailySnapshot(LocalDate.of(2026, 7, 26));

        List<MetricSnapshot> result = snapshotService.dailyBetween(
                LocalDate.of(2026, 7, 21), LocalDate.of(2026, 7, 25));

        // 应只包含 22、24 两天的快照（不含 20 和 26）
        Set<LocalDate> dates = result.stream()
                .map(MetricSnapshot::getSnapshotDate)
                .collect(Collectors.toSet());
        assertTrue(dates.contains(LocalDate.of(2026, 7, 22)));
        assertTrue(dates.contains(LocalDate.of(2026, 7, 24)));
        assertFalse(dates.contains(LocalDate.of(2026, 7, 20)));
        assertFalse(dates.contains(LocalDate.of(2026, 7, 26)));
    }

    // ===== backfill =====

    @Test
    void backfill_generatesForAllDaysInRange() {
        createCp("RESUME_RECEIVED");

        int count = snapshotService.backfill(
                LocalDate.of(2026, 7, 20), LocalDate.of(2026, 7, 22));

        // 3 天 * 每天若干指标 > 0
        assertTrue(count > 0);

        List<MetricSnapshot> trend = snapshotService.trend(
                SnapshotService.METRIC_TOTAL_APPLIED, "DAILY", null);
        assertEquals(3, trend.size());
    }

    @Test
    void backfill_rejectsInvalidRange() {
        assertThrows(IllegalArgumentException.class, () ->
                snapshotService.backfill(LocalDate.of(2026, 7, 25), LocalDate.of(2026, 7, 20)));
    }

    // ===== 跨租户隔离 =====

    @Test
    void crossTenant_snapshotIsolation() {
        createCp("RESUME_RECEIVED");
        snapshotService.generateDailySnapshot(LocalDate.of(2026, 7, 25));

        // 切到 B 租户
        TenantContext.setTenantId(8L);
        List<MetricSnapshot> bTrend = snapshotService.trend(
                SnapshotService.METRIC_TOTAL_APPLIED, "DAILY", null);
        assertTrue(bTrend.isEmpty());

        // B 租户生成自己的快照
        createCp("RESUME_RECEIVED");
        createCp("RESUME_RECEIVED");
        snapshotService.generateDailySnapshot(LocalDate.of(2026, 7, 25));
        List<MetricSnapshot> bSnap = snapshotService.trend(
                SnapshotService.METRIC_TOTAL_APPLIED, "DAILY", null);
        assertEquals(1, bSnap.size());
        assertEquals(2.0, bSnap.get(0).getMetricValue(), 0.001);

        // 切回 A 租户，只看到 A 的快照（值为 1）
        TenantContext.setTenantId(7L);
        List<MetricSnapshot> aSnap = snapshotService.trend(
                SnapshotService.METRIC_TOTAL_APPLIED, "DAILY", null);
        assertEquals(1, aSnap.size());
        assertEquals(1.0, aSnap.get(0).getMetricValue(), 0.001);
        assertEquals(7L, aSnap.get(0).getTenantId());
    }

    // ===== 多指标趋势对比 =====

    @Test
    void compare_returnsSeriesForEachMetricCode() {
        createCp("RESUME_RECEIVED");
        createCp("SCREENED");

        snapshotService.generateDailySnapshot(LocalDate.of(2026, 7, 25));

        Map<String, List<Map<String, Object>>> result = snapshotService.compare(
                List.of(SnapshotService.METRIC_TOTAL_APPLIED, SnapshotService.METRIC_SCREENED),
                "DAILY", null);

        assertEquals(2, result.size());
        assertTrue(result.containsKey(SnapshotService.METRIC_TOTAL_APPLIED));
        assertTrue(result.containsKey(SnapshotService.METRIC_SCREENED));
        assertEquals(1, result.get(SnapshotService.METRIC_TOTAL_APPLIED).size());
    }

    // ===== 辅助方法 =====

    private CandidatePosition createCp(String stage) {
        CandidatePosition cp = new CandidatePosition();
        cp.setCandidateId(System.nanoTime());
        cp.setPositionName("Java 工程师");
        cp.setStage(stage);
        cp.setVersion(0);
        return candidatePositions.save(cp);
    }
}
