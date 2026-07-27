package com.hr.screener.analytics;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface MetricSnapshotRepository extends JpaRepository<MetricSnapshot, Long> {

    Optional<MetricSnapshot> findByTenantIdAndSnapshotDateAndPeriodTypeAndMetricCodeAndDimensionKey(
            Long tenantId, LocalDate snapshotDate, String periodType,
            String metricCode, String dimensionKey);

    List<MetricSnapshot> findByTenantIdAndMetricCodeAndPeriodTypeOrderBySnapshotDateAsc(
            Long tenantId, String metricCode, String periodType);

    List<MetricSnapshot> findByTenantIdAndMetricCodeAndDimensionKeyAndPeriodTypeOrderBySnapshotDateAsc(
            Long tenantId, String metricCode, String dimensionKey, String periodType);

    List<MetricSnapshot> findByTenantIdAndSnapshotDateAndPeriodType(
            Long tenantId, LocalDate snapshotDate, String periodType);

    List<MetricSnapshot> findByTenantIdAndSnapshotDateBetweenAndPeriodTypeOrderBySnapshotDateAsc(
            Long tenantId, LocalDate start, LocalDate end, String periodType);

    /** 用于幂等性：判断某天某指标的快照是否已生成 */
    boolean existsByTenantIdAndSnapshotDateAndPeriodTypeAndMetricCodeAndDimensionKey(
            Long tenantId, LocalDate snapshotDate, String periodType,
            String metricCode, String dimensionKey);
}
