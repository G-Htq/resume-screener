package com.hr.screener.analytics;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface MetricEventRepository extends JpaRepository<MetricEvent, Long> {

    Optional<MetricEvent> findByTenantIdAndEventKey(Long tenantId, String eventKey);

    List<MetricEvent> findByTenantIdAndEventTypeOrderByOccurredAtDesc(Long tenantId, String eventType);

    List<MetricEvent> findByTenantIdAndMetricCodeOrderByOccurredAtDesc(Long tenantId, String metricCode);

    List<MetricEvent> findByTenantIdAndDimensionKeyOrderByOccurredAtDesc(Long tenantId, String dimensionKey);

    List<MetricEvent> findByTenantIdAndOccurredAtBetweenOrderByOccurredAtDesc(
            Long tenantId, LocalDateTime start, LocalDateTime end);

    List<MetricEvent> findByTenantIdAndEventTypeAndOccurredAtBetweenOrderByOccurredAtDesc(
            Long tenantId, String eventType, LocalDateTime start, LocalDateTime end);

    List<MetricEvent> findByTenantIdAndMetricCodeAndOccurredAtBetweenOrderByOccurredAtDesc(
            Long tenantId, String metricCode, LocalDateTime start, LocalDateTime end);

    /**
     * 按事件类型聚合：统计某时间段内每个 eventType 的事件计数与值之和。
     * 返回行：[eventType, count, sumValue]
     */
    @Query("SELECT e.eventType, COUNT(e), COALESCE(SUM(e.metricValue), 0.0) " +
            "FROM MetricEvent e " +
            "WHERE e.tenantId = :tenantId " +
            "AND e.occurredAt >= :start AND e.occurredAt < :end " +
            "GROUP BY e.eventType ORDER BY e.eventType")
    List<Object[]> aggregateByEventType(@Param("tenantId") Long tenantId,
                                        @Param("start") LocalDateTime start,
                                        @Param("end") LocalDateTime end);

    /**
     * 按维度聚合：统计某指标码下每个 dimensionKey 的事件计数与值之和。
     */
    @Query("SELECT e.dimensionKey, COUNT(e), COALESCE(SUM(e.metricValue), 0.0) " +
            "FROM MetricEvent e " +
            "WHERE e.tenantId = :tenantId " +
            "AND e.metricCode = :metricCode " +
            "AND e.occurredAt >= :start AND e.occurredAt < :end " +
            "GROUP BY e.dimensionKey ORDER BY e.dimensionKey")
    List<Object[]> aggregateByDimension(@Param("tenantId") Long tenantId,
                                        @Param("metricCode") String metricCode,
                                        @Param("start") LocalDateTime start,
                                        @Param("end") LocalDateTime end);
}
