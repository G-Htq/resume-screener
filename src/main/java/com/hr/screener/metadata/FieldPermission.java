package com.hr.screener.metadata;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 字段权限（RBAC+ABAC）。
 *
 * <p>组合角色码 + 数据范围做权限控制。多规则匹配时取 priority 最高的。
 *
 * <p>唯一键：(tenant_id, field_id, role_code, data_scope)
 *
 * <p>角色：SUPER_ADMIN/TENANT_ADMIN/HR_MANAGER/HR_VIEWER
 * data_scope：SELF/DEPT/DEPT_AND_SUB/ALL
 * mask_strategy：NONE/MASK_PHONE/MASK_EMAIL/MASK_ID_CARD/MASK_FULL
 */
@Entity
@Table(name = "field_permission",
        uniqueConstraints = @UniqueConstraint(
                name = "field_perm_tenant_field_role_scope_key",
                columnNames = {"tenant_id", "field_id", "role_code", "data_scope"}))
public class FieldPermission extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "field_id", nullable = false)
    private Long fieldId;

    @Column(name = "role_code", nullable = false, length = 50)
    private String roleCode;

    /** SELF/DEPT/DEPT_AND_SUB/ALL */
    @Column(name = "data_scope", nullable = false, length = 30)
    private String dataScope = "ALL";

    @Column(name = "can_view", nullable = false)
    private Boolean canView = true;

    @Column(name = "can_edit", nullable = false)
    private Boolean canEdit = false;

    /** NONE/MASK_PHONE/MASK_EMAIL/MASK_ID_CARD/MASK_FULL */
    @Column(name = "mask_strategy", nullable = false, length = 30)
    private String maskStrategy = "NONE";

    @Column(nullable = false)
    private Integer priority = 0;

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
    public String getRoleCode() { return roleCode; }
    public void setRoleCode(String roleCode) { this.roleCode = roleCode; }
    public String getDataScope() { return dataScope; }
    public void setDataScope(String dataScope) { this.dataScope = dataScope; }
    public Boolean getCanView() { return canView; }
    public void setCanView(Boolean canView) { this.canView = canView; }
    public Boolean getCanEdit() { return canEdit; }
    public void setCanEdit(Boolean canEdit) { this.canEdit = canEdit; }
    public String getMaskStrategy() { return maskStrategy; }
    public void setMaskStrategy(String maskStrategy) { this.maskStrategy = maskStrategy; }
    public Integer getPriority() { return priority; }
    public void setPriority(Integer priority) { this.priority = priority; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
