package com.hr.screener.config;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * 系统配置实体 — 支持三层配置：全局（tenant_id=NULL）、租户级、默认值
 *
 * 集成说明：
 * - 主系统通过 IntegrationController 下发全局配置（tenant_id=NULL）
 * - 子管理员通过 ConfigController 管理本租户配置（tenant_id=当前租户）
 * - ConfigService 按优先级读取：租户配置 > 全局配置 > application.properties默认值
 */
@Entity
@Table(name = "sys_config")
public class ConfigEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 租户ID，NULL表示全局配置（主系统下发） */
    private Long tenantId;

    /** 配置键，如 llm.deepseek.api-key */
    @Column(nullable = false, length = 200)
    private String configKey;

    /** 配置值（敏感信息加密存储） */
    @Column(columnDefinition = "TEXT")
    private String configValue;

    /** 配置类型 */
    @Column(length = 20)
    private String configType;

    /** 是否敏感信息（API Key等，展示时脱敏） */
    private boolean secret;

    /** 配置说明 */
    @Column(length = 500)
    private String description;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    // 构造器
    public ConfigEntity() {}

    public ConfigEntity(Long tenantId, String configKey, String configValue,
                        String configType, boolean secret, String description) {
        this.tenantId = tenantId;
        this.configKey = configKey;
        this.configValue = configValue;
        this.configType = configType;
        this.secret = secret;
        this.description = description;
    }

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public String getConfigKey() { return configKey; }
    public void setConfigKey(String configKey) { this.configKey = configKey; }
    public String getConfigValue() { return configValue; }
    public void setConfigValue(String configValue) { this.configValue = configValue; }
    public String getConfigType() { return configType; }
    public void setConfigType(String configType) { this.configType = configType; }
    public boolean isSecret() { return secret; }
    public void setSecret(boolean secret) { this.secret = secret; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
