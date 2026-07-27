package com.hr.screener.analytics;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.annotation.SaMode;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 驾驶舱 REST API。
 *
 * <p>前缀：/api/analytics
 *
 * <p>分组：
 * <ul>
 *   <li>实时指标：漏斗、效率、编制、需求、Offer、入职</li>
 *   <li>同步健康：连接器状态、成功率、最近记录</li>
 *   <li>事件查询：按类型/指标码/时间段</li>
 *   <li>快照管理：生成（DAILY/WEEKLY/MONTHLY）、补生成、历史趋势</li>
 * </ul>
 *
 * <p>权限：所有读取操作要求 HR_VIEWER 及以上角色；快照生成要求 HR_MANAGER 及以上。
 */
@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

    private final MetricService metricService;
    private final SnapshotService snapshotService;

    public AnalyticsController(MetricService metricService, SnapshotService snapshotService) {
        this.metricService = metricService;
        this.snapshotService = snapshotService;
    }

    // ==================== 实时指标 ====================

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/dashboard")
    public Map<String, Object> dashboard() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("funnel", metricService.funnel());
        result.put("efficiency", metricService.efficiency());
        result.put("manpower", metricService.manpowerSummary());
        result.put("requests", metricService.requestStats());
        result.put("offers", metricService.offerStats());
        result.put("onboarding", metricService.onboardingStats());
        result.put("sync_health", metricService.syncHealthSummary(7));
        return result;
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/funnel")
    public List<Map<String, Object>> funnel() {
        return metricService.funnel();
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/funnel/full")
    public List<Map<String, Object>> fullFunnel() {
        return metricService.fullFunnel();
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/efficiency")
    public Map<String, Object> efficiency() {
        return metricService.efficiency();
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/manpower")
    public Map<String, Object> manpower() {
        return metricService.manpowerSummary();
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/requests")
    public Map<String, Object> requests() {
        return metricService.requestStats();
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/offers")
    public Map<String, Object> offers() {
        return metricService.offerStats();
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/onboarding")
    public Map<String, Object> onboarding() {
        return metricService.onboardingStats();
    }

    // ==================== 同步健康 ====================

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/sync-health")
    public Map<String, Object> syncHealth(
            @RequestParam(defaultValue = "7") int recentDays) {
        return metricService.syncHealthSummary(recentDays);
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/sync-health/detail")
    public Map<String, Object> syncHealthDetail(
            @RequestParam(required = false) String connectorType,
            @RequestParam(defaultValue = "50") int limit) {
        return metricService.syncHealthDetail(connectorType, limit);
    }

    // ==================== 事件查询 ====================

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/events")
    public List<MetricEvent> events(
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String metricCode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime end) {
        if (start != null && end != null) {
            return metricService.eventsBetween(start, end, eventType, metricCode);
        }
        if (eventType != null && !eventType.isBlank()) {
            return metricService.eventsByType(eventType);
        }
        if (metricCode != null && !metricCode.isBlank()) {
            return metricService.eventsByMetricCode(metricCode);
        }
        return List.of();
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/events/aggregate-by-type")
    public List<Map<String, Object>> aggregateByType(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime end) {
        return metricService.aggregateEventsByType(start, end);
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/events/aggregate-by-dimension")
    public List<Map<String, Object>> aggregateByDimension(
            @RequestParam String metricCode,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime end) {
        return metricService.aggregateEventsByDimension(metricCode, start, end);
    }

    // ==================== 快照管理 ====================

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/snapshots/daily")
    public ResponseEntity<Map<String, Object>> generateDaily(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        int count = snapshotService.generateDailySnapshot(date);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("date", date);
        body.put("period_type", "DAILY");
        body.put("generated", count);
        return ResponseEntity.ok(body);
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/snapshots/weekly")
    public ResponseEntity<Map<String, Object>> generateWeekly(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate anyDateInWeek) {
        int count = snapshotService.generateWeeklySnapshot(anyDateInWeek);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("any_date_in_week", anyDateInWeek);
        body.put("period_type", "WEEKLY");
        body.put("generated", count);
        return ResponseEntity.ok(body);
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/snapshots/monthly")
    public ResponseEntity<Map<String, Object>> generateMonthly(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate anyDateInMonth) {
        int count = snapshotService.generateMonthlySnapshot(anyDateInMonth);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("any_date_in_month", anyDateInMonth);
        body.put("period_type", "MONTHLY");
        body.put("generated", count);
        return ResponseEntity.ok(body);
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/snapshots/backfill")
    public ResponseEntity<Map<String, Object>> backfill(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end) {
        int count = snapshotService.backfill(start, end);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("start", start);
        body.put("end", end);
        body.put("generated", count);
        return ResponseEntity.ok(body);
    }

    // ==================== 历史趋势查询 ====================

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/snapshots/trend")
    public List<MetricSnapshot> trend(
            @RequestParam String metricCode,
            @RequestParam(defaultValue = "DAILY") String periodType,
            @RequestParam(required = false) String dimensionKey) {
        return snapshotService.trend(metricCode, periodType, dimensionKey);
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/snapshots/daily")
    public List<MetricSnapshot> dailyAt(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return snapshotService.dailyAt(date);
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/snapshots/daily/between")
    public List<MetricSnapshot> dailyBetween(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end) {
        return snapshotService.dailyBetween(start, end);
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/snapshots/compare")
    public Map<String, List<Map<String, Object>>> compare(
            @RequestParam String metricCodes,
            @RequestParam(defaultValue = "DAILY") String periodType,
            @RequestParam(required = false) String dimensionKey) {
        List<String> codes = Arrays.stream(metricCodes.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        return snapshotService.compare(codes, periodType, dimensionKey);
    }
}
