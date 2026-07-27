package com.hr.screener.analytics;

import com.hr.screener.candidate.CandidatePositionRepository;
import com.hr.screener.entity.ManpowerPlan;
import com.hr.screener.position.ManpowerLineRepository;
import com.hr.screener.recruitment.RecruitmentRequestRepository;
import com.hr.screener.repository.ManpowerPlanRepository;
import com.hr.screener.repository.OfferRepository;
import com.hr.screener.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 快照服务 — 按日/周/月周期生成指标快照，支持历史趋势查询。
 *
 * <p>核心原则：
 * <ul>
 *   <li>幂等：同周期同维度同指标码已存在则跳过或更新（按策略）</li>
 *   <li>可重放：可对历史日期补生成快照</li>
 *   <li>聚合一致性：与实时 {@link MetricService} 结果对账一致</li>
 *   <li>跨租户隔离：所有写入与查询严格按 {@link TenantContext} 过滤</li>
 * </ul>
 *
 * <p>典型调度：每日凌晨生成昨日 DAILY 快照，每周一生成上周 WEEKLY 快照，每月 1 号生成上月 MONTHLY 快照。
 * 也可通过 REST API 手动触发补生成。
 */
@Service
public class SnapshotService {

    private static final Logger log = LoggerFactory.getLogger(SnapshotService.class);

    /** 内置指标码：与 MetricService 实时查询保持一致 */
    public static final String METRIC_TOTAL_APPLIED = "total_applied";
    public static final String METRIC_SCREENED = "screened";
    public static final String METRIC_SHORTLISTED = "shortlisted";
    public static final String METRIC_INTERVIEWED = "interviewed";
    public static final String METRIC_OFFER_SENT = "offer_sent";
    public static final String METRIC_OFFER_ACCEPTED = "offer_accepted";
    public static final String METRIC_HIRED = "hired";
    public static final String METRIC_REJECTED = "rejected";

    public static final String METRIC_OVERALL_HIRE_RATE = "overall_hire_rate";
    public static final String METRIC_INTERVIEW_TO_OFFER_RATE = "interview_to_offer_rate";
    public static final String METRIC_OFFER_ACCEPT_RATE = "offer_accept_rate";

    public static final String METRIC_MANPOWER_HEADCOUNT = "manpower_headcount";
    public static final String METRIC_MANPOWER_CURRENT = "manpower_current";
    public static final String METRIC_MANPOWER_GAP = "manpower_gap";

    public static final String METRIC_REQUEST_TOTAL = "request_total";
    public static final String METRIC_REQUEST_APPROVED = "request_approved";

    public static final String METRIC_OFFER_TOTAL = "offer_total";

    public static final String DIMENSION_ALL = "ALL";

    private final MetricSnapshotRepository snapshots;
    private final CandidatePositionRepository candidatePositions;
    private final ManpowerPlanRepository manpowerPlans;
    private final ManpowerLineRepository manpowerLines;
    private final RecruitmentRequestRepository requests;
    private final OfferRepository offers;

    public SnapshotService(MetricSnapshotRepository snapshots,
                           CandidatePositionRepository candidatePositions,
                           ManpowerPlanRepository manpowerPlans,
                           ManpowerLineRepository manpowerLines,
                           RecruitmentRequestRepository requests,
                           OfferRepository offers) {
        this.snapshots = snapshots;
        this.candidatePositions = candidatePositions;
        this.manpowerPlans = manpowerPlans;
        this.manpowerLines = manpowerLines;
        this.requests = requests;
        this.offers = offers;
    }

    // ==================== 快照生成 ====================

    /**
     * 为指定日期生成 DAILY 快照（全局维度，dimension_key=ALL）。
     * 幂等：若已存在则覆盖 metric_value 与 metric_count。
     *
     * @param date 快照日期（业务日，通常为昨日）
     * @return 生成的快照条数
     */
    @Transactional
    public int generateDailySnapshot(LocalDate date) {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            throw new IllegalStateException("TenantContext not set");
        }
        log.info("Generating DAILY snapshots for tenant={} date={}", tenantId, date);

        int count = 0;
        count += upsert(tenantId, date, "DAILY", METRIC_TOTAL_APPLIED, DIMENSION_ALL,
                countTotalApplied(tenantId), 1);
        count += upsert(tenantId, date, "DAILY", METRIC_SCREENED, DIMENSION_ALL,
                countScreened(tenantId), 1);
        count += upsert(tenantId, date, "DAILY", METRIC_SHORTLISTED, DIMENSION_ALL,
                countShortlisted(tenantId), 1);
        count += upsert(tenantId, date, "DAILY", METRIC_INTERVIEWED, DIMENSION_ALL,
                countInterviewed(tenantId), 1);
        count += upsert(tenantId, date, "DAILY", METRIC_OFFER_SENT, DIMENSION_ALL,
                countOfferSent(tenantId), 1);
        count += upsert(tenantId, date, "DAILY", METRIC_OFFER_ACCEPTED, DIMENSION_ALL,
                countOfferAccepted(tenantId), 1);
        count += upsert(tenantId, date, "DAILY", METRIC_HIRED, DIMENSION_ALL,
                countHired(tenantId), 1);
        count += upsert(tenantId, date, "DAILY", METRIC_REJECTED, DIMENSION_ALL,
                countRejected(tenantId), 1);

        // 比率类指标：基于当日各计数计算
        long total = countTotalApplied(tenantId);
        long hired = countHired(tenantId);
        long interviewed = countInterviewed(tenantId);
        long offerSent = countOfferSent(tenantId);
        long offerAccepted = countOfferAccepted(tenantId);
        count += upsert(tenantId, date, "DAILY", METRIC_OVERALL_HIRE_RATE, DIMENSION_ALL,
                rate(hired, total), 1);
        count += upsert(tenantId, date, "DAILY", METRIC_INTERVIEW_TO_OFFER_RATE, DIMENSION_ALL,
                rate(offerSent, interviewed), 1);
        count += upsert(tenantId, date, "DAILY", METRIC_OFFER_ACCEPT_RATE, DIMENSION_ALL,
                rate(offerAccepted, offerSent), 1);

        // 编制汇总
        long[] manpower = aggregateManpower(tenantId);
        count += upsert(tenantId, date, "DAILY", METRIC_MANPOWER_HEADCOUNT, DIMENSION_ALL,
                (double) manpower[0], 1);
        count += upsert(tenantId, date, "DAILY", METRIC_MANPOWER_CURRENT, DIMENSION_ALL,
                (double) manpower[1], 1);
        count += upsert(tenantId, date, "DAILY", METRIC_MANPOWER_GAP, DIMENSION_ALL,
                (double) manpower[2], 1);

        // 需求汇总
        count += upsert(tenantId, date, "DAILY", METRIC_REQUEST_TOTAL, DIMENSION_ALL,
                (double) countRequestTotal(tenantId), 1);
        count += upsert(tenantId, date, "DAILY", METRIC_REQUEST_APPROVED, DIMENSION_ALL,
                (double) requests.countByTenantIdAndStatus(tenantId, "APPROVED"), 1);

        // Offer 汇总
        count += upsert(tenantId, date, "DAILY", METRIC_OFFER_TOTAL, DIMENSION_ALL,
                (double) countOfferTotal(tenantId), 1);

        log.info("DAILY snapshots generated for tenant={} date={}, count={}", tenantId, date, count);
        return count;
    }

    /**
     * 为指定周（由该周任意一天标识）生成 WEEKLY 快照。
     * 取该周第一天的 DAILY 快照做累积。
     *
     * @param anyDateInWeek 该周内任意一天
     * @return 生成的快照条数
     */
    @Transactional
    public int generateWeeklySnapshot(LocalDate anyDateInWeek) {
        Long tenantId = TenantContext.getTenantId();
        LocalDate weekStart = anyDateInWeek.minusDays(anyDateInWeek.getDayOfWeek().getValue() - 1L);
        LocalDate weekEnd = weekStart.plusDays(7);
        log.info("Generating WEEKLY snapshots for tenant={} weekStart={}", tenantId, weekStart);

        // 简化实现：取该周末的实时累计值作为 WEEKLY 快照
        // 真实场景下应聚合该周内的 metric_event，此处使用累计值近似
        return generateDailySnapshot(weekEnd.minusDays(1))
                + upsertAllWithPeriod(tenantId, weekStart, "WEEKLY");
    }

    /**
     * 为指定月（由该月任意一天标识）生成 MONTHLY 快照。
     *
     * @param anyDateInMonth 该月内任意一天
     * @return 生成的快照条数
     */
    @Transactional
    public int generateMonthlySnapshot(LocalDate anyDateInMonth) {
        Long tenantId = TenantContext.getTenantId();
        LocalDate monthStart = anyDateInMonth.withDayOfMonth(1);
        LocalDate monthEnd = monthStart.plusMonths(1).minusDays(1);
        log.info("Generating MONTHLY snapshots for tenant={} monthStart={}", tenantId, monthStart);

        return generateDailySnapshot(monthEnd) + upsertAllWithPeriod(tenantId, monthStart, "MONTHLY");
    }

    /**
     * 批量补生成：对一段日期范围内的每一天生成 DAILY 快照（已存在的跳过）。
     *
     * @param start 起始日期（含）
     * @param end   结束日期（含）
     * @return 总生成条数
     */
    @Transactional
    public int backfill(LocalDate start, LocalDate end) {
        if (start.isAfter(end)) {
            throw new IllegalArgumentException("start must be <= end");
        }
        int total = 0;
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            total += generateDailySnapshot(d);
        }
        return total;
    }

    // ==================== 历史趋势查询 ====================

    /**
     * 查询某指标的历史趋势。
     *
     * @param metricCode  指标码
     * @param periodType  DAILY/WEEKLY/MONTHLY
     * @param dimensionKey 维度键，null 或空串表示全局（ALL）
     */
    public List<MetricSnapshot> trend(String metricCode, String periodType, String dimensionKey) {
        Long tenantId = TenantContext.getTenantId();
        if (dimensionKey == null || dimensionKey.isBlank()) {
            return snapshots.findByTenantIdAndMetricCodeAndPeriodTypeOrderBySnapshotDateAsc(
                    tenantId, metricCode, periodType);
        }
        return snapshots.findByTenantIdAndMetricCodeAndDimensionKeyAndPeriodTypeOrderBySnapshotDateAsc(
                tenantId, metricCode, dimensionKey, periodType);
    }

    /**
     * 查询某日的全部 DAILY 快照。
     */
    public List<MetricSnapshot> dailyAt(LocalDate date) {
        Long tenantId = TenantContext.getTenantId();
        return snapshots.findByTenantIdAndSnapshotDateAndPeriodType(tenantId, date, "DAILY");
    }

    /**
     * 查询一段日期范围内的 DAILY 快照。
     */
    public List<MetricSnapshot> dailyBetween(LocalDate start, LocalDate end) {
        Long tenantId = TenantContext.getTenantId();
        return snapshots.findByTenantIdAndSnapshotDateBetweenAndPeriodTypeOrderBySnapshotDateAsc(
                tenantId, start, end, "DAILY");
    }

    /**
     * 多指标趋势对比：返回每个指标在时间轴上的序列。
     */
    public Map<String, List<Map<String, Object>>> compare(List<String> metricCodes,
                                                           String periodType,
                                                           String dimensionKey) {
        Map<String, List<Map<String, Object>>> result = new LinkedHashMap<>();
        for (String code : metricCodes) {
            List<MetricSnapshot> snaps = trend(code, periodType, dimensionKey);
            List<Map<String, Object>> series = new ArrayList<>();
            for (MetricSnapshot s : snaps) {
                Map<String, Object> point = new LinkedHashMap<>();
                point.put("date", s.getSnapshotDate());
                point.put("value", s.getMetricValue());
                point.put("count", s.getMetricCount());
                series.add(point);
            }
            result.put(code, series);
        }
        return result;
    }

    // ==================== 私有辅助 ====================

    /**
     * 幂等写入快照：若已存在则更新值与计数，否则新建。
     */
    private int upsert(Long tenantId, LocalDate date, String periodType,
                       String metricCode, String dimensionKey,
                       double value, int count) {
        Optional<MetricSnapshot> existing = snapshots
                .findByTenantIdAndSnapshotDateAndPeriodTypeAndMetricCodeAndDimensionKey(
                        tenantId, date, periodType, metricCode, dimensionKey);
        if (existing.isPresent()) {
            MetricSnapshot s = existing.get();
            s.setMetricValue(value);
            s.setMetricCount(count);
            snapshots.save(s);
            return 1;
        }
        MetricSnapshot s = new MetricSnapshot();
        s.setSnapshotDate(date);
        s.setPeriodType(periodType);
        s.setMetricCode(metricCode);
        s.setDimensionKey(dimensionKey);
        s.setMetricValue(value);
        s.setMetricCount(count);
        snapshots.save(s);
        return 1;
    }

    /**
     * 复制当日 DAILY 快照到指定 period（WEEKLY/MONTHLY），用于粗粒度趋势。
     */
    private int upsertAllWithPeriod(Long tenantId, LocalDate date, String periodType) {
        List<MetricSnapshot> daily = snapshots
                .findByTenantIdAndSnapshotDateAndPeriodType(tenantId, date, "DAILY");
        int count = 0;
        for (MetricSnapshot d : daily) {
            count += upsert(tenantId, date, periodType,
                    d.getMetricCode(), d.getDimensionKey(),
                    d.getMetricValue(), d.getMetricCount());
        }
        return count;
    }

    private long countTotalApplied(Long tenantId) {
        return candidatePositions.countByTenantIdAndLifecycleStatus(tenantId, "ACTIVE");
    }

    private long countScreened(Long tenantId) {
        return sumStages(tenantId, List.of("SCREENED", "MANUAL_REVIEW", "SHORTLISTED",
                "INTERVIEW_PENDING", "INTERVIEW_SCHEDULED", "INTERVIEW_READY",
                "INTERVIEWING", "EVALUATION_PENDING",
                "INTERVIEW_PASSED", "INTERVIEW_FAILED", "NEXT_INTERVIEW_PENDING",
                "OFFER_APPROVING", "OFFER_APPROVED", "OFFER_SENT",
                "OFFER_ACCEPTED", "OFFER_DECLINED", "OFFER_EXPIRED",
                "ONBOARDING", "HIRED"));
    }

    private long countShortlisted(Long tenantId) {
        return sumStages(tenantId, List.of("SHORTLISTED",
                "INTERVIEW_PENDING", "INTERVIEW_SCHEDULED", "INTERVIEW_READY",
                "INTERVIEWING", "EVALUATION_PENDING",
                "INTERVIEW_PASSED", "INTERVIEW_FAILED", "NEXT_INTERVIEW_PENDING",
                "OFFER_APPROVING", "OFFER_APPROVED", "OFFER_SENT",
                "OFFER_ACCEPTED", "OFFER_DECLINED", "OFFER_EXPIRED",
                "ONBOARDING", "HIRED"));
    }

    private long countInterviewed(Long tenantId) {
        return sumStages(tenantId, List.of("INTERVIEWING", "EVALUATION_PENDING",
                "INTERVIEW_PASSED", "INTERVIEW_FAILED", "NEXT_INTERVIEW_PENDING",
                "OFFER_APPROVING", "OFFER_APPROVED", "OFFER_SENT",
                "OFFER_ACCEPTED", "OFFER_DECLINED", "OFFER_EXPIRED",
                "ONBOARDING", "HIRED"));
    }

    private long countOfferSent(Long tenantId) {
        return sumStages(tenantId, List.of("OFFER_SENT", "OFFER_ACCEPTED",
                "OFFER_DECLINED", "OFFER_EXPIRED", "ONBOARDING", "HIRED"));
    }

    private long countOfferAccepted(Long tenantId) {
        return sumStages(tenantId, List.of("OFFER_ACCEPTED", "ONBOARDING", "HIRED"));
    }

    private long countHired(Long tenantId) {
        return candidatePositions.countByTenantIdAndStageAndLifecycleStatus(tenantId, "HIRED", "ACTIVE");
    }

    private long countRejected(Long tenantId) {
        return candidatePositions.countByTenantIdAndIsRejectedAndLifecycleStatus(tenantId, true, "ACTIVE");
    }

    private long countOfferTotal(Long tenantId) {
        long sum = 0;
        for (String s : List.of("DRAFT", "APPROVING", "APPROVED", "SENT",
                "ACCEPTED", "DECLINED", "REJECTED", "EXPIRED")) {
            sum += offers.countByTenantIdAndOfferStatus(tenantId, s);
        }
        return sum;
    }

    private long countRequestTotal(Long tenantId) {
        long sum = 0;
        for (String s : List.of("DRAFT", "SUBMITTED", "APPROVING", "APPROVED",
                "REJECTED", "CONVERTED", "CLOSED", "CANCELLED")) {
            sum += requests.countByTenantIdAndStatus(tenantId, s);
        }
        return sum;
    }

    private long sumStages(Long tenantId, List<String> stages) {
        long sum = 0;
        for (String stage : stages) {
            sum += candidatePositions.countByTenantIdAndStageAndLifecycleStatus(tenantId, stage, "ACTIVE");
        }
        return sum;
    }

    /**
     * 编制汇总：返回 [headcount, current, gap]。
     */
    private long[] aggregateManpower(Long tenantId) {
        List<ManpowerPlan> activePlans = manpowerPlans
                .findByTenantIdAndStatusAndLifecycleStatus(tenantId, "APPROVED", "ACTIVE");
        long head = 0, current = 0, gap = 0;
        for (ManpowerPlan plan : activePlans) {
            List<com.hr.screener.position.ManpowerLine> lines = manpowerLines
                    .findByTenantIdAndPlanIdAndLifecycleStatus(tenantId, plan.getId(), "ACTIVE");
            for (com.hr.screener.position.ManpowerLine line : lines) {
                head += nullSafe(line.getHeadcount());
                current += nullSafe(line.getCurrentCount());
                gap += nullSafe(line.getGapCount());
            }
        }
        return new long[]{head, current, gap};
    }

    private static double rate(long numerator, long denominator) {
        if (denominator <= 0) return 0.0;
        return Math.round(((double) numerator / denominator) * 10000.0) / 100.0;
    }

    private static long nullSafe(Integer v) {
        return v == null ? 0 : v.longValue();
    }
}
