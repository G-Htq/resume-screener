package com.hr.screener.analytics;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 指标事件 — 业务发生时追加的原子事件。
 *
 * <p>append-only；幂等键 (tenant_id, event_key) 避免重复写入。
 *
 * <p>用途：实时漏斗、效率计算、事件溯源。
 */
@Entity
@Table(name = "metric_event",
        uniqueConstraints = @UniqueConstraint(
                name = "metric_event_tenant_key_key",
                columnNames = {"tenant_id", "event_key"}))
public class MetricEvent extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 幂等键：业务唯一标识（如 candidate_position_id + ":" + stage） */
    @Column(name = "event_key", nullable = false, length = 200)
    private String eventKey;

    /** CANDIDATE_APPLIED/STAGE_CHANGED/INTERVIEW_DONE/OFFER_SENT/ONBOARDED/SYNC_DONE 等 */
    @Column(name = "event_type", nullable = false, length = 50)
    private String eventType;

    /** 关联的指标码 */
    @Column(name = "metric_code", nullable = false, length = 50)
    private String metricCode;

    @Column(name = "metric_value", nullable = false)
    private Double metricValue = 1.0;

    /** 维度键（如 department_id:3,position_id:5） */
    @Column(name = "dimension_key", length = 200)
    private String dimensionKey;

    /** 维度值（可读串） */
    @Column(name = "dimension_value", length = 500)
    private String dimensionValue;

    @Column(name = "business_id")
    private Long businessId;

    @Column(name = "trace_id", length = 64)
    private String traceId;

    /** 业务发生时间 */
    @Column(name = "occurred_at", nullable = false)
    private LocalDateTime occurredAt;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        if (this.occurredAt == null) this.occurredAt = this.createdAt;
        if (this.metricValue == null) this.metricValue = 1.0;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getEventKey() { return eventKey; }
    public void setEventKey(String eventKey) { this.eventKey = eventKey; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public String getMetricCode() { return metricCode; }
    public void setMetricCode(String metricCode) { this.metricCode = metricCode; }
    public Double getMetricValue() { return metricValue; }
    public void setMetricValue(Double metricValue) { this.metricValue = metricValue; }
    public String getDimensionKey() { return dimensionKey; }
    public void setDimensionKey(String dimensionKey) { this.dimensionKey = dimensionKey; }
    public String getDimensionValue() { return dimensionValue; }
    public void setDimensionValue(String dimensionValue) { this.dimensionValue = dimensionValue; }
    public Long getBusinessId() { return businessId; }
    public void setBusinessId(Long businessId) { this.businessId = businessId; }
    public String getTraceId() { return traceId; }
    public void setTraceId(String traceId) { this.traceId = traceId; }
    public LocalDateTime getOccurredAt() { return occurredAt; }
    public void setOccurredAt(LocalDateTime occurredAt) { this.occurredAt = occurredAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
