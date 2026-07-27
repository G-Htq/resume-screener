package com.hr.screener.tenant;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * 租户实体基类 — 所有业务表继承此类，自动携带 tenant_id
 */
@MappedSuperclass
public abstract class BaseTenantEntity {

    // READ_ONLY：响应中返回（便于调试），但禁止从客户端 JSON 请求体中设置，
    // 防止租户隔离被绕过。tenantId 由 onBaseCreate() 从 TenantContext 自动注入。
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    @Column(name = "tenant_id")
    private Long tenantId;

    @Column(updatable = false)
    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    @PrePersist
    protected void onBaseCreate() {
        if (this.tenantId == null) {
            this.tenantId = TenantContext.getTenantId();
        }
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onBaseUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
