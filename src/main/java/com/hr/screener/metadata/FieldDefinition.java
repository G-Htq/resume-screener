package com.hr.screener.metadata;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 字段定义 — 字段中心核心实体。
 *
 * <p>字段编码发布后不可修改；被引用的字段禁止删除，只能停用（status=DEPRECATED）。
 *
 * <p>状态机：DRAFT -> PUBLISHED -> DEPRECATED
 *
 * <p>唯一键：(tenant_id, object_type, field_code)
 */
@Entity
@Table(name = "field_definition",
        uniqueConstraints = @UniqueConstraint(
                name = "field_def_tenant_object_code_key",
                columnNames = {"tenant_id", "object_type", "field_code"}))
public class FieldDefinition extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** CANDIDATE/RESUME/POSITION/RECRUITMENT_REQUEST 等 */
    @Column(name = "object_type", nullable = false, length = 50)
    private String objectType;

    /** 字段编码（如 candidate_source） */
    @Column(name = "field_code", nullable = false, length = 100)
    private String fieldCode;

    /** STRING/NUMBER/DATE/DATETIME/BOOLEAN/ENUM/JSON/REFERENCE */
    @Column(name = "field_type", nullable = false, length = 30)
    private String fieldType;

    /** 系统内置字段，不可删除 */
    @Column(name = "is_system", nullable = false)
    private Boolean isSystem = false;

    /** DRAFT/PUBLISHED/DEPRECATED */
    @Column(nullable = false, length = 20)
    private String status = "DRAFT";

    /** 当前生效版本 ID */
    @Column(name = "current_version_id")
    private Long currentVersionId;

    @Column(length = 500)
    private String description;

    @Column(name = "created_by")
    private Long createdBy;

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
    public String getObjectType() { return objectType; }
    public void setObjectType(String objectType) { this.objectType = objectType; }
    public String getFieldCode() { return fieldCode; }
    public void setFieldCode(String fieldCode) { this.fieldCode = fieldCode; }
    public String getFieldType() { return fieldType; }
    public void setFieldType(String fieldType) { this.fieldType = fieldType; }
    public Boolean getIsSystem() { return isSystem; }
    public void setIsSystem(Boolean isSystem) { this.isSystem = isSystem; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getCurrentVersionId() { return currentVersionId; }
    public void setCurrentVersionId(Long currentVersionId) { this.currentVersionId = currentVersionId; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Long getCreatedBy() { return createdBy; }
    public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
