package com.hr.screener.metadata;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 字段变更审计（append-only）。
 *
 * <p>entity_type：DEFINITION/VERSION/PERMISSION/MAPPING/VALUE
 * action：CREATE/UPDATE/PUBLISH/DEPRECATE/DELETE
 */
@Entity
@Table(name = "field_change_log")
public class FieldChangeLog extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** DEFINITION/VERSION/PERMISSION/MAPPING/VALUE */
    @Column(name = "entity_type", nullable = false, length = 30)
    private String entityType;

    @Column(name = "entity_id", nullable = false)
    private Long entityId;

    @Column(name = "field_id")
    private Long fieldId;

    /** CREATE/UPDATE/PUBLISH/DEPRECATE/DELETE */
    @Column(nullable = false, length = 30)
    private String action;

    @Column(name = "from_snapshot", columnDefinition = "TEXT")
    private String fromSnapshot;

    @Column(name = "to_snapshot", columnDefinition = "TEXT")
    private String toSnapshot;

    @Column(name = "operated_by")
    private Long operatedBy;

    @Column(name = "operated_at", nullable = false)
    private LocalDateTime operatedAt;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        if (this.operatedAt == null) this.operatedAt = this.createdAt;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getEntityType() { return entityType; }
    public void setEntityType(String entityType) { this.entityType = entityType; }
    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }
    public Long getFieldId() { return fieldId; }
    public void setFieldId(Long fieldId) { this.fieldId = fieldId; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getFromSnapshot() { return fromSnapshot; }
    public void setFromSnapshot(String fromSnapshot) { this.fromSnapshot = fromSnapshot; }
    public String getToSnapshot() { return toSnapshot; }
    public void setToSnapshot(String toSnapshot) { this.toSnapshot = toSnapshot; }
    public Long getOperatedBy() { return operatedBy; }
    public void setOperatedBy(Long operatedBy) { this.operatedBy = operatedBy; }
    public LocalDateTime getOperatedAt() { return operatedAt; }
    public void setOperatedAt(LocalDateTime operatedAt) { this.operatedAt = operatedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
