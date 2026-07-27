package com.hr.screener.recruitment;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 计划-需求多对多关联。
 *
 * <p>一个招聘计划可汇总多个招聘需求；一个需求只能转换为一个计划。
 * 转换后需求状态变为 CONVERTED，link 表记录转换关系。
 */
@Entity
@Table(name = "hr_plan_request_link",
        uniqueConstraints = @UniqueConstraint(
                name = "hr_plan_request_link_tenant_request_key",
                columnNames = {"tenant_id", "request_id"}))
public class PlanRequestLink extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "plan_id", nullable = false)
    private Long planId;

    @Column(name = "request_id", nullable = false)
    private Long requestId;

    @Column(name = "converted_at")
    private LocalDateTime convertedAt;

    @Column(name = "converted_by")
    private Long convertedBy;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getPlanId() { return planId; }
    public void setPlanId(Long planId) { this.planId = planId; }
    public Long getRequestId() { return requestId; }
    public void setRequestId(Long requestId) { this.requestId = requestId; }
    public LocalDateTime getConvertedAt() { return convertedAt; }
    public void setConvertedAt(LocalDateTime convertedAt) { this.convertedAt = convertedAt; }
    public Long getConvertedBy() { return convertedBy; }
    public void setConvertedBy(Long convertedBy) { this.convertedBy = convertedBy; }
}
