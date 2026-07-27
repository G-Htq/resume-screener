package com.hr.screener.integration.model;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;

import java.time.LocalDateTime;

@Entity
@Table(name = "integration_cursor",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_integration_cursor",
                columnNames = {"tenant_id", "connector_type", "object_type"}))
public class IntegrationCursor extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "connector_type", nullable = false, length = 40)
    private String connectorType;

    @Column(name = "object_type", nullable = false, length = 40)
    private String objectType;

    @Column(name = "cursor_value", length = 500)
    private String cursorValue;

    @Column(name = "watermark_at")
    private LocalDateTime watermarkAt;

    @Version
    @Column(nullable = false)
    private long version;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getConnectorType() { return connectorType; }
    public void setConnectorType(String connectorType) { this.connectorType = connectorType; }
    public String getObjectType() { return objectType; }
    public void setObjectType(String objectType) { this.objectType = objectType; }
    public String getCursorValue() { return cursorValue; }
    public void setCursorValue(String cursorValue) { this.cursorValue = cursorValue; }
    public LocalDateTime getWatermarkAt() { return watermarkAt; }
    public void setWatermarkAt(LocalDateTime watermarkAt) { this.watermarkAt = watermarkAt; }
    public long getVersion() { return version; }
    public void setVersion(long version) { this.version = version; }
}
