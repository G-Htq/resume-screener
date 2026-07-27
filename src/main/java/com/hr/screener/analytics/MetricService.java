package com.hr.screener.analytics;

import com.hr.screener.candidate.CandidatePositionRepository;
import com.hr.screener.entity.ManpowerPlan;
import com.hr.screener.position.ManpowerLineRepository;
import com.hr.screener.recruitment.RecruitmentRequestRepository;
import com.hr.screener.repository.ManpowerPlanRepository;
import com.hr.screener.repository.OfferRepository;
import com.hr.screener.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 指标服务 — 驾驶舱核心查询入口。
 *
 * <p>职责：
 * <ul>
 *   <li>写入原子指标事件（幂等：基于 event_key 去重）</li>
 *   <li>实时漏斗：按 stage 统计候选人岗位分布</li>
 *   <li>效率指标：转化率、面试率、Offer 率、入职率、拒绝率</li>
 *   <li>编制汇总：总编制 / 当前在岗 / 缺口</li>
 *   <li>需求统计：按状态分类</li>
 *   <li>Offer 统计：按状态分类</li>
 *   <li>同步健康：连接器最近状态、成功率</li>
 * </ul>
 *
 * <p>所有查询严格按 {@link TenantContext#getTenantId()} 过滤，确保跨租户隔离。
 * 漏斗/效率基于业务表实时聚合，确保与明细对账一致。
 */
@Service
public class MetricService {

    /** 漏斗阶段顺序（与候选人岗位流程状态机一致） */
    public static final List<String> FUNNEL_STAGES = List.of(
            "RESUME_RECEIVED", "PARSING", "PARSED", "SCREENING", "SCREENED",
            "MANUAL_REVIEW", "SHORTLISTED", "SCREEN_REJECTED",
            "INTERVIEW_PENDING", "INTERVIEW_SCHEDULED", "INTERVIEW_READY",
            "INTERVIEWING", "EVALUATION_PENDING",
            "INTERVIEW_PASSED", "INTERVIEW_FAILED", "NEXT_INTERVIEW_PENDING",
            "OFFER_APPROVING", "OFFER_APPROVED", "OFFER_SENT",
            "OFFER_ACCEPTED", "OFFER_DECLINED", "OFFER_EXPIRED",
            "ONBOARDING", "HIRED", "NO_SHOW");

    /** 主漏斗展示阶段（精简视图，用于驾驶舱前端） */
    public static final List<String> PRIMARY_FUNNEL = List.of(
            "RESUME_RECEIVED", "SCREENED", "SHORTLISTED",
            "INTERVIEW_PENDING", "INTERVIEWING", "INTERVIEW_PASSED",
            "OFFER_SENT", "OFFER_ACCEPTED", "HIRED");

    private final MetricEventRepository events;
    private final MetricSnapshotRepository snapshots;
    private final SyncHealthRepository syncHealth;
    private final CandidatePositionRepository candidatePositions;
    private final ManpowerPlanRepository manpowerPlans;
    private final ManpowerLineRepository manpowerLines;
    private final RecruitmentRequestRepository requests;
    private final OfferRepository offers;

    public MetricService(MetricEventRepository events,
                         MetricSnapshotRepository snapshots,
                         SyncHealthRepository syncHealth,
                         CandidatePositionRepository candidatePositions,
                         ManpowerPlanRepository manpowerPlans,
                         ManpowerLineRepository manpowerLines,
                         RecruitmentRequestRepository requests,
                         OfferRepository offers) {
        this.events = events;
        this.snapshots = snapshots;
        this.syncHealth = syncHealth;
        this.candidatePositions = candidatePositions;
        this.manpowerPlans = manpowerPlans;
        this.manpowerLines = manpowerLines;
        this.requests = requests;
        this.offers = offers;
    }

    // ==================== 事件写入 ====================

    /**
     * 幂等写入指标事件。同一 (tenant, eventKey) 已存在则不重复写入。
     */
    @Transactional
    public MetricEvent recordEvent(RecordEventCommand cmd) {
        Long tenantId = TenantContext.getTenantId();
        Optional<MetricEvent> existing = events.findByTenantIdAndEventKey(tenantId, cmd.eventKey());
        if (existing.isPresent()) {
            return existing.get();
        }
        MetricEvent e = new MetricEvent();
        e.setEventKey(cmd.eventKey());
        e.setEventType(cmd.eventType());
        e.setMetricCode(cmd.metricCode());
        e.setMetricValue(cmd.metricValue() == null ? 1.0 : cmd.metricValue());
        e.setDimensionKey(cmd.dimensionKey());
        e.setDimensionValue(cmd.dimensionValue());
        e.setBusinessId(cmd.businessId());
        e.setTraceId(cmd.traceId());
        e.setOccurredAt(cmd.occurredAt() == null ? LocalDateTime.now() : cmd.occurredAt());
        return events.save(e);
    }

    // ==================== 漏斗 ====================

    /**
     * 主漏斗：返回精简视图各阶段计数。
     */
    public List<Map<String, Object>> funnel() {
        Long tenantId = TenantContext.getTenantId();
        List<Map<String, Object>> result = new ArrayList<>();
        for (String stage : PRIMARY_FUNNEL) {
            long count = candidatePositions.countByTenantIdAndStageAndLifecycleStatus(tenantId, stage, "ACTIVE");
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("stage", stage);
            row.put("count", count);
            result.add(row);
        }
        return result;
    }

    /**
     * 完整漏斗：返回所有阶段计数（含终态）。
     */
    public List<Map<String, Object>> fullFunnel() {
        Long tenantId = TenantContext.getTenantId();
        List<Map<String, Object>> result = new ArrayList<>();
        for (String stage : FUNNEL_STAGES) {
            long count = candidatePositions.countByTenantIdAndStage(tenantId, stage);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("stage", stage);
            row.put("count", count);
            result.add(row);
        }
        return result;
    }

    // ==================== 效率指标 ====================

    /**
     * 效率指标：转化率、面试率、Offer 率、入职率、拒绝率。
     *
     * <p>分子 = 进入过该阶段及之后阶段的候选人数（基于 stage 统计）。
     */
    public Map<String, Object> efficiency() {
        Long tenantId = TenantContext.getTenantId();

        long total = candidatePositions.countByTenantIdAndLifecycleStatus(tenantId, "ACTIVE");
        long screened = countActiveStages(tenantId, List.of(
                "SCREENED", "MANUAL_REVIEW", "SHORTLISTED",
                "INTERVIEW_PENDING", "INTERVIEW_SCHEDULED", "INTERVIEW_READY",
                "INTERVIEWING", "EVALUATION_PENDING",
                "INTERVIEW_PASSED", "INTERVIEW_FAILED", "NEXT_INTERVIEW_PENDING",
                "OFFER_APPROVING", "OFFER_APPROVED", "OFFER_SENT",
                "OFFER_ACCEPTED", "OFFER_DECLINED", "OFFER_EXPIRED",
                "ONBOARDING", "HIRED"));
        long shortlisted = countActiveStages(tenantId, List.of(
                "SHORTLISTED",
                "INTERVIEW_PENDING", "INTERVIEW_SCHEDULED", "INTERVIEW_READY",
                "INTERVIEWING", "EVALUATION_PENDING",
                "INTERVIEW_PASSED", "INTERVIEW_FAILED", "NEXT_INTERVIEW_PENDING",
                "OFFER_APPROVING", "OFFER_APPROVED", "OFFER_SENT",
                "OFFER_ACCEPTED", "OFFER_DECLINED", "OFFER_EXPIRED",
                "ONBOARDING", "HIRED"));
        long interviewed = countActiveStages(tenantId, List.of(
                "INTERVIEWING", "EVALUATION_PENDING",
                "INTERVIEW_PASSED", "INTERVIEW_FAILED", "NEXT_INTERVIEW_PENDING",
                "OFFER_APPROVING", "OFFER_APPROVED", "OFFER_SENT",
                "OFFER_ACCEPTED", "OFFER_DECLINED", "OFFER_EXPIRED",
                "ONBOARDING", "HIRED"));
        long offerSent = countActiveStages(tenantId, List.of(
                "OFFER_SENT", "OFFER_ACCEPTED", "OFFER_DECLINED", "OFFER_EXPIRED",
                "ONBOARDING", "HIRED"));
        long offerAccepted = countActiveStages(tenantId, List.of(
                "OFFER_ACCEPTED", "ONBOARDING", "HIRED"));
        long hired = candidatePositions.countByTenantIdAndStageAndLifecycleStatus(tenantId, "HIRED", "ACTIVE");
        long rejected = candidatePositions.countByTenantIdAndIsRejectedAndLifecycleStatus(
                tenantId, true, "ACTIVE");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total_applied", total);
        result.put("screened", screened);
        result.put("shortlisted", shortlisted);
        result.put("interviewed", interviewed);
        result.put("offer_sent", offerSent);
        result.put("offer_accepted", offerAccepted);
        result.put("hired", hired);
        result.put("rejected", rejected);
        result.put("resume_to_screen_rate", rate(screened, total));
        result.put("screen_to_interview_rate", rate(interviewed, screened));
        result.put("interview_to_offer_rate", rate(offerSent, interviewed));
        result.put("offer_to_hire_rate", rate(hired, offerSent));
        result.put("overall_hire_rate", rate(hired, total));
        result.put("rejection_rate", rate(rejected, total));
        return result;
    }

    /**
     * 入职统计：累计入职数、本月入职数。
     */
    public Map<String, Object> onboardingStats() {
        Long tenantId = TenantContext.getTenantId();
        long totalHired = candidatePositions.countByTenantIdAndHiredAtNotNull(tenantId);
        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        LocalDateTime monthEnd = monthStart.plusMonths(1);
        long monthHired = candidatePositions.countByTenantIdAndHiredAtBetween(tenantId, monthStart, monthEnd);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total_hired", totalHired);
        result.put("month_hired", monthHired);
        return result;
    }

    // ==================== 编制汇总 ====================

    /**
     * 编制汇总：统计当前租户所有 ACTIVE 计划下的编制行汇总。
     */
    public Map<String, Object> manpowerSummary() {
        Long tenantId = TenantContext.getTenantId();
        List<ManpowerPlan> activePlans = manpowerPlans
                .findByTenantIdAndStatusAndLifecycleStatus(tenantId, "APPROVED", "ACTIVE");

        long totalHeadcount = 0;
        long totalCurrent = 0;
        long totalGap = 0;
        for (ManpowerPlan plan : activePlans) {
            List<com.hr.screener.position.ManpowerLine> lines = manpowerLines
                    .findByTenantIdAndPlanIdAndLifecycleStatus(tenantId, plan.getId(), "ACTIVE");
            for (com.hr.screener.position.ManpowerLine line : lines) {
                totalHeadcount += nullSafe(line.getHeadcount());
                totalCurrent += nullSafe(line.getCurrentCount());
                totalGap += nullSafe(line.getGapCount());
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("plan_count", activePlans.size());
        result.put("total_headcount", totalHeadcount);
        result.put("total_current", totalCurrent);
        result.put("total_gap", totalGap);
        result.put("fulfillment_rate", rate(totalCurrent, totalHeadcount));
        return result;
    }

    // ==================== 需求统计 ====================

    public Map<String, Object> requestStats() {
        Long tenantId = TenantContext.getTenantId();
        long draft = requests.countByTenantIdAndStatus(tenantId, "DRAFT");
        long submitted = requests.countByTenantIdAndStatus(tenantId, "SUBMITTED");
        long approving = requests.countByTenantIdAndStatus(tenantId, "APPROVING");
        long approved = requests.countByTenantIdAndStatus(tenantId, "APPROVED");
        long rejected = requests.countByTenantIdAndStatus(tenantId, "REJECTED");
        long converted = requests.countByTenantIdAndStatus(tenantId, "CONVERTED");
        long closed = requests.countByTenantIdAndStatus(tenantId, "CLOSED");
        long cancelled = requests.countByTenantIdAndStatus(tenantId, "CANCELLED");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("draft", draft);
        result.put("submitted", submitted);
        result.put("approving", approving);
        result.put("approved", approved);
        result.put("rejected", rejected);
        result.put("converted", converted);
        result.put("closed", closed);
        result.put("cancelled", cancelled);
        long total = draft + submitted + approving + approved + rejected + converted + closed + cancelled;
        result.put("total", total);
        return result;
    }

    // ==================== Offer 统计 ====================

    public Map<String, Object> offerStats() {
        Long tenantId = TenantContext.getTenantId();
        long draft = offers.countByTenantIdAndOfferStatus(tenantId, "DRAFT");
        long approving = offers.countByTenantIdAndOfferStatus(tenantId, "APPROVING");
        long approved = offers.countByTenantIdAndOfferStatus(tenantId, "APPROVED");
        long sent = offers.countByTenantIdAndOfferStatus(tenantId, "SENT");
        long accepted = offers.countByTenantIdAndOfferStatus(tenantId, "ACCEPTED");
        long declined = offers.countByTenantIdAndOfferStatus(tenantId, "DECLINED");
        long rejected = offers.countByTenantIdAndOfferStatus(tenantId, "REJECTED");
        long expired = offers.countByTenantIdAndOfferStatus(tenantId, "EXPIRED");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("draft", draft);
        result.put("approving", approving);
        result.put("approved", approved);
        result.put("sent", sent);
        result.put("accepted", accepted);
        result.put("declined", declined);
        result.put("rejected", rejected);
        result.put("expired", expired);
        long total = draft + approving + approved + sent + accepted + declined + rejected + expired;
        result.put("total", total);
        // Offer 接受率：接受数 / 已发送中已结案部分
        result.put("offer_accept_rate", rate(accepted, sent + accepted + declined + expired));
        return result;
    }

    // ==================== 同步健康 ====================

    /**
     * 同步健康汇总：各连接器最近一次状态与近 N 天成功率。
     */
    public Map<String, Object> syncHealthSummary(int recentDays) {
        Long tenantId = TenantContext.getTenantId();
        LocalDateTime after = LocalDateTime.now().minusDays(recentDays);

        List<Object[]> agg = syncHealth.aggregateByConnector(tenantId, after);
        List<Map<String, Object>> connectors = new ArrayList<>();
        for (Object[] row : agg) {
            String connectorType = (String) row[0];
            long total = ((Number) row[1]).longValue();
            long success = ((Number) row[2]).longValue();
            java.time.LocalDateTime lastAt = row[3] instanceof java.time.LocalDateTime
                    ? (java.time.LocalDateTime) row[3]
                    : null;

            SyncHealth latest = syncHealth.findLatestByConnector(tenantId, connectorType);

            Map<String, Object> c = new LinkedHashMap<>();
            c.put("connector_type", connectorType);
            c.put("total_runs", total);
            c.put("success_runs", success);
            c.put("success_rate", rate(success, total));
            c.put("last_run_at", lastAt);
            c.put("last_status", latest == null ? null : latest.getStatus());
            c.put("last_error_code", latest == null ? null : latest.getErrorCode());
            c.put("last_error_message", latest == null ? null : latest.getErrorMessage());
            c.put("last_cursor_watermark", latest == null ? null : latest.getCursorWatermark());
            connectors.add(c);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("recent_days", recentDays);
        result.put("connectors", connectors);
        return result;
    }

    /**
     * 同步健康明细：按连接器列最近 N 条记录。
     */
    public Map<String, Object> syncHealthDetail(String connectorType, int limit) {
        Long tenantId = TenantContext.getTenantId();
        List<SyncHealth> list;
        if (connectorType == null || connectorType.isBlank()) {
            list = syncHealth.findByTenantIdOrderByCreatedAtDesc(tenantId);
        } else {
            list = syncHealth.findByTenantIdAndConnectorTypeOrderByCreatedAtDesc(tenantId, connectorType);
        }
        if (list.size() > limit) {
            list = list.subList(0, limit);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("connector_type", connectorType);
        result.put("limit", limit);
        result.put("records", list);
        return result;
    }

    // ==================== 事件查询 ====================

    /**
     * 按事件类型查询事件列表。
     */
    public List<MetricEvent> eventsByType(String eventType) {
        Long tenantId = TenantContext.getTenantId();
        return events.findByTenantIdAndEventTypeOrderByOccurredAtDesc(tenantId, eventType);
    }

    /**
     * 按指标码查询事件列表。
     */
    public List<MetricEvent> eventsByMetricCode(String metricCode) {
        Long tenantId = TenantContext.getTenantId();
        return events.findByTenantIdAndMetricCodeOrderByOccurredAtDesc(tenantId, metricCode);
    }

    /**
     * 查询时间段内事件，可按 eventType / metricCode 过滤。
     */
    public List<MetricEvent> eventsBetween(LocalDateTime start, LocalDateTime end,
                                           String eventType, String metricCode) {
        Long tenantId = TenantContext.getTenantId();
        if (eventType != null && !eventType.isBlank()) {
            return events.findByTenantIdAndEventTypeAndOccurredAtBetweenOrderByOccurredAtDesc(
                    tenantId, eventType, start, end);
        }
        if (metricCode != null && !metricCode.isBlank()) {
            return events.findByTenantIdAndMetricCodeAndOccurredAtBetweenOrderByOccurredAtDesc(
                    tenantId, metricCode, start, end);
        }
        return events.findByTenantIdAndOccurredAtBetweenOrderByOccurredAtDesc(tenantId, start, end);
    }

    /**
     * 事件聚合：按 eventType 分组统计。
     */
    public List<Map<String, Object>> aggregateEventsByType(LocalDateTime start, LocalDateTime end) {
        Long tenantId = TenantContext.getTenantId();
        List<Object[]> rows = events.aggregateByEventType(tenantId, start, end);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object[] row : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("event_type", row[0]);
            m.put("count", ((Number) row[1]).longValue());
            m.put("sum_value", ((Number) row[2]).doubleValue());
            result.add(m);
        }
        return result;
    }

    /**
     * 事件聚合：按 dimensionKey 分组统计。
     */
    public List<Map<String, Object>> aggregateEventsByDimension(String metricCode,
                                                                 LocalDateTime start,
                                                                 LocalDateTime end) {
        Long tenantId = TenantContext.getTenantId();
        List<Object[]> rows = events.aggregateByDimension(tenantId, metricCode, start, end);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object[] row : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("dimension_key", row[0]);
            m.put("count", ((Number) row[1]).longValue());
            m.put("sum_value", ((Number) row[2]).doubleValue());
            result.add(m);
        }
        return result;
    }

    // ==================== 快照代理（委托给 SnapshotService） ====================

    /**
     * 查询某指标的历史趋势快照。委托给 SnapshotService 实现。
     * 此处保留接口便于 Controller 直接注入 MetricService。
     */
    public List<com.hr.screener.analytics.MetricSnapshot> snapshotTrend(String metricCode,
                                                                         String periodType,
                                                                         String dimensionKey) {
        Long tenantId = TenantContext.getTenantId();
        if (dimensionKey == null || dimensionKey.isBlank()) {
            return snapshots.findByTenantIdAndMetricCodeAndPeriodTypeOrderBySnapshotDateAsc(
                    tenantId, metricCode, periodType);
        }
        return snapshots.findByTenantIdAndMetricCodeAndDimensionKeyAndPeriodTypeOrderBySnapshotDateAsc(
                tenantId, metricCode, dimensionKey, periodType);
    }

    // ==================== 私有辅助 ====================

    private long countActiveStages(Long tenantId, List<String> stages) {
        long sum = 0;
        for (String stage : stages) {
            sum += candidatePositions.countByTenantIdAndStageAndLifecycleStatus(tenantId, stage, "ACTIVE");
        }
        return sum;
    }

    private static double rate(long numerator, long denominator) {
        if (denominator <= 0) return 0.0;
        return Math.round(((double) numerator / denominator) * 10000.0) / 100.0;
    }

    private static long nullSafe(Integer v) {
        return v == null ? 0 : v.longValue();
    }

    /**
     * 事件写入命令。
     *
     * @param eventKey       幂等键（业务唯一标识）
     * @param eventType      事件类型
     * @param metricCode     指标码
     * @param metricValue    指标值（默认 1.0）
     * @param dimensionKey   维度键
     * @param dimensionValue 维度值
     * @param businessId     关联业务 ID
     * @param traceId        链路追踪 ID
     * @param occurredAt     业务发生时间（默认当前时间）
     */
    public record RecordEventCommand(String eventKey,
                                     String eventType,
                                     String metricCode,
                                     Double metricValue,
                                     String dimensionKey,
                                     String dimensionValue,
                                     Long businessId,
                                     String traceId,
                                     LocalDateTime occurredAt) {
    }
}
