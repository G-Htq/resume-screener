package com.hr.screener.analytics;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 指标快照 — 按日/周/月聚合的周期性快照。
 *
 * <p>幂等键 (tenant_id, snapshot_date, period_type, metric_code, dimension_key)：
 * 同周期同维度重复生成会触发唯一约束冲突，调用方应先查询再决定是否更新。
 */
@Entity
@Table(name = "metric_snapshot",
        uniqueConstraints = @UniqueConstraint(
                name = "metric_snap_tenant_date_period_metric_dim_key",
                columnNames = {"tenant_id", "snapshot_date", "period_type",
                        "metric_code", "dimension_key"}))
public class MetricSnapshot extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "snapshot_date", nullable = false)
    private LocalDate snapshotDate;

    /** DAILY/WEEKLY/MONTHLY */
    @Column(name = "period_type", nullable = false, length = 20)
    private String periodType = "DAILY";

    @Column(name = "metric_code", nullable = false, length = 50)
    private String metricCode;

    /** 维度键，ALL 表示全局 */
    @Column(name = "dimension_key", nullable = false, length = 200)
    private String dimensionKey = "ALL";

    @Column(name = "metric_value", nullable = false)
    private Double metricValue;

    @Column(name = "metric_count", nullable = false)
    private Integer metricCount = 0;

    /** JSON 扩展（分位数等） */
    @Column(name = "extra", columnDefinition = "TEXT")
    private String extra;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        if (this.dimensionKey == null) this.dimensionKey = "ALL";
        if (this.periodType == null) this.periodType = "DAILY";
        if (this.metricCount == null) this.metricCount = 0;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public LocalDate getSnapshotDate() { return snapshotDate; }
    public void setSnapshotDate(LocalDate snapshotDate) { this.snapshotDate = snapshotDate; }
    public String getPeriodType() { return periodType; }
    public void setPeriodType(String periodType) { this.periodType = periodType; }
    public String getMetricCode() { return metricCode; }
    public void setMetricCode(String metricCode) { this.metricCode = metricCode; }
    public String getDimensionKey() { return dimensionKey; }
    public void setDimensionKey(String dimensionKey) { this.dimensionKey = dimensionKey; }
    public Double getMetricValue() { return metricValue; }
    public void setMetricValue(Double metricValue) { this.metricValue = metricValue; }
    public Integer getMetricCount() { return metricCount; }
    public void setMetricCount(Integer metricCount) { this.metricCount = metricCount; }
    public String getExtra() { return extra; }
    public void setExtra(String extra) { this.extra = extra; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
