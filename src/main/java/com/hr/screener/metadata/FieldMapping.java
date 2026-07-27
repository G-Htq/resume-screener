package com.hr.screener.metadata;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 外部字段映射 — 连接器与本地字段的映射。
 *
 * <p>唯一键：(tenant_id, field_id, connector_type, external_field, direction)
 */
@Entity
@Table(name = "field_mapping",
        uniqueConstraints = @UniqueConstraint(
                name = "field_map_tenant_field_conn_ext_dir_key",
                columnNames = {"tenant_id", "field_id", "connector_type", "external_field", "direction"}))
public class FieldMapping extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "field_id", nullable = false)
    private Long fieldId;

    /** JDY/DINGTALK */
    @Column(name = "connector_type", nullable = false, length = 30)
    private String connectorType;

    @Column(name = "external_field", nullable = false, length = 200)
    private String externalField;

    @Column(name = "external_label", length = 200)
    private String externalLabel;

    /** INBOUND/OUTBOUND/BIDIRECTIONAL */
    @Column(nullable = false, length = 20)
    private String direction = "INBOUND";

    @Column(length = 100)
    private String transformer;

    @Column(name = "transformer_config", columnDefinition = "TEXT")
    private String transformerConfig;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getFieldId() { return fieldId; }
    public void setFieldId(Long fieldId) { this.fieldId = fieldId; }
    public String getConnectorType() { return connectorType; }
    public void setConnectorType(String connectorType) { this.connectorType = connectorType; }
    public String getExternalField() { return externalField; }
    public void setExternalField(String externalField) { this.externalField = externalField; }
    public String getExternalLabel() { return externalLabel; }
    public void setExternalLabel(String externalLabel) { this.externalLabel = externalLabel; }
    public String getDirection() { return direction; }
    public void setDirection(String direction) { this.direction = direction; }
    public String getTransformer() { return transformer; }
    public void setTransformer(String transformer) { this.transformer = transformer; }
    public String getTransformerConfig() { return transformerConfig; }
    public void setTransformerConfig(String transformerConfig) { this.transformerConfig = transformerConfig; }
    public Boolean getIsActive() { return isActive; }
    public void setIsActive(Boolean isActive) { this.isActive = isActive; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
