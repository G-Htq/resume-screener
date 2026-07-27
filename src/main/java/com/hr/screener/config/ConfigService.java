package com.hr.screener.config;

import com.hr.screener.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 配置服务 — 三层配置读取
 *
 * 优先级：租户配置 > 全局配置（主系统下发） > application.properties默认值
 *
 * 集成说明：
 * - 主系统通过 setGlobalConfig() 下发全局配置
 * - 子管理员通过 setTenantConfig() 管理本租户配置
 * - 业务代码通过 getString/getInt/getBoolean 读取配置，自动按优先级返回
 */
@Slf4j
@Service
public class ConfigService {

    private final ConfigRepository configRepository;

    /**
     * 子管理员可管理的配置键白名单
     * 不在此列表的配置项，子管理员无法查看或修改
     */
    public static final Set<String> TENANT_ALLOWED_KEYS = Set.of(
            "llm.deepseek.api-key",
            "llm.qwen.api-key",
            "llm.wenxin.api-key",
            "llm.wenxin.secret-key",
            "llm.zhipu.api-key",
            "llm.moonshot.api-key",
            "llm.yi.api-key",
            "llm.mimo.api-key",
            "llm.default.provider",
            "jdy.app-id",
            "jdy.app-secret",
            "jdy.webhook-secret",
            "jdy.form.resume.entry-id",
            "jdy.form.resume.field-mapping",
            "jdy.pull.enabled",
            "jdy.pull.interval-seconds",
            "jdy.pull.batch-size",
            "dingtalk.corp-id",
            "dingtalk.agent-id",
            "dingtalk.app-key",
            "dingtalk.app-secret",
            "dingtalk.callback-token",
            "dingtalk.callback-aes-key",
            "dingtalk.org-sync.enabled",
            "dingtalk.notification.enabled",
            // 邮件导入（IMAP）配置
            "mail.imap.host",
            "mail.imap.port",
            "mail.imap.username",
            "mail.imap.password",
            "mail.imap.folder",
            "mail.imap.ssl-strict",
            "mail.import.enabled",
            "mail.import.subject-filter",
            "mail.import.auto-screen"
    );

    /**
     * 敏感配置键（API Key等），展示时需要脱敏
     */
    public static final Set<String> SENSITIVE_KEYS = Set.of(
            "llm.deepseek.api-key",
            "llm.qwen.api-key",
            "llm.wenxin.api-key",
            "llm.wenxin.secret-key",
            "llm.zhipu.api-key",
            "llm.moonshot.api-key",
            "llm.yi.api-key",
            "llm.mimo.api-key",
            "jdy.app-secret",
            "jdy.webhook-secret",
            "dingtalk.app-key",
            "dingtalk.app-secret",
            "dingtalk.callback-token",
            "dingtalk.callback-aes-key",
            "mail.imap.password"
    );

    public ConfigService(ConfigRepository configRepository) {
        this.configRepository = configRepository;
    }

    // ==================== 读取配置 ====================

    /**
     * 读取字符串配置（按优先级）
     */
    public String getString(String key, String defaultValue) {
        Long tenantId = TenantContext.getTenantId();

        // 1. 先查租户配置
        if (tenantId != null) {
            Optional<ConfigEntity> tenantConfig = configRepository.findByTenantIdAndConfigKey(tenantId, key);
            if (tenantConfig.isPresent() && tenantConfig.get().getConfigValue() != null) {
                return tenantConfig.get().getConfigValue();
            }
        }

        // 2. 再查全局配置
        Optional<ConfigEntity> globalConfig = configRepository.findByTenantIdIsNullAndConfigKey(key);
        if (globalConfig.isPresent() && globalConfig.get().getConfigValue() != null) {
            return globalConfig.get().getConfigValue();
        }

        // 3. 默认值
        return defaultValue;
    }

    public int getInt(String key, int defaultValue) {
        String value = getString(key, null);
        if (value == null) return defaultValue;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        String value = getString(key, null);
        if (value == null) return defaultValue;
        return "true".equalsIgnoreCase(value) || "1".equals(value);
    }

    /**
     * 只读取当前租户自己的配置，不回退全局值。
     * 用于 Webhook 密钥等必须形成租户安全边界的配置。
     */
    public String getTenantStringStrict(String key, String defaultValue) {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) return defaultValue;
        return configRepository.findByTenantIdAndConfigKey(tenantId, key)
                .map(ConfigEntity::getConfigValue)
                .filter(Objects::nonNull)
                .orElse(defaultValue);
    }

    // ==================== 写入配置 ====================

    /**
     * 设置租户级配置（子管理员操作）
     * @return true如果设置成功
     */
    public boolean setTenantConfig(String key, String value, String description) {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            log.warn("设置租户配置失败：无法获取租户ID, key={}", key);
            return false;
        }

        if (!isTenantAllowed(key)) {
            log.warn("子管理员尝试修改非白名单配置: key={}, tenantId={}", key, tenantId);
            return false;
        }

        return saveConfig(tenantId, key, value, "STRING", SENSITIVE_KEYS.contains(key), description);
    }

    /**
     * 设置全局配置（主系统下发）
     * 集成接口：主系统通过 IntegrationController 调用此方法
     */
    public boolean setGlobalConfig(String key, String value, String description) {
        return saveConfig(null, key, value, "STRING", SENSITIVE_KEYS.contains(key), description);
    }

    /**
     * 批量设置全局配置（主系统启动时下发）
     */
    public void setGlobalConfigs(Map<String, String> configs) {
        configs.forEach((key, value) -> {
            saveConfig(null, key, value, "STRING", SENSITIVE_KEYS.contains(key), null);
        });
        log.info("批量设置全局配置: {}项", configs.size());
    }

    private boolean saveConfig(Long tenantId, String key, String value,
                               String type, boolean secret, String description) {
        try {
            ConfigEntity entity;
            if (tenantId != null) {
                entity = configRepository.findByTenantIdAndConfigKey(tenantId, key)
                        .orElse(new ConfigEntity(tenantId, key, value, type, secret, description));
            } else {
                entity = configRepository.findByTenantIdIsNullAndConfigKey(key)
                        .orElse(new ConfigEntity(null, key, value, type, secret, description));
            }
            entity.setConfigValue(value);
            if (description != null) entity.setDescription(description);
            configRepository.save(entity);
            log.info("配置已保存: key={}, tenantId={}", key, tenantId);
            return true;
        } catch (Exception e) {
            log.error("保存配置失败: key={}, tenantId={}", key, tenantId, e);
            return false;
        }
    }

    // ==================== 查询配置（管理界面用） ====================

    /**
     * 获取当前租户可管理的所有配置（脱敏）
     */
    public List<Map<String, Object>> getTenantConfigsForDisplay() {
        Long tenantId = TenantContext.getTenantId();
        List<Map<String, Object>> result = new ArrayList<>();

        for (String key : TENANT_ALLOWED_KEYS) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", key);
            item.put("sensitive", SENSITIVE_KEYS.contains(key));

            // 查租户配置
            String value = null;
            boolean hasTenantConfig = false;
            if (tenantId != null) {
                Optional<ConfigEntity> tenantConfig = configRepository.findByTenantIdAndConfigKey(tenantId, key);
                if (tenantConfig.isPresent()) {
                    value = tenantConfig.get().getConfigValue();
                    hasTenantConfig = true;
                    item.put("description", tenantConfig.get().getDescription());
                }
            }

            // 如果租户没配，查全局
            if (!hasTenantConfig) {
                Optional<ConfigEntity> globalConfig = configRepository.findByTenantIdIsNullAndConfigKey(key);
                if (globalConfig.isPresent()) {
                    value = globalConfig.get().getConfigValue();
                    item.put("description", globalConfig.get().getDescription());
                    item.put("source", "global");
                } else {
                    item.put("source", "default");
                }
            } else {
                item.put("source", "tenant");
            }

            // 脱敏
            item.put("value", maskSensitive(value, SENSITIVE_KEYS.contains(key)));
            item.put("configured", value != null && !value.isEmpty()
                    && !value.equals("sk-placeholder") && !value.equals("placeholder"));

            result.add(item);
        }

        return result;
    }

    /**
     * 获取全局配置（主系统集成接口用）
     */
    public List<ConfigEntity> getGlobalConfigs() {
        return configRepository.findByTenantIdIsNull();
    }

    /**
     * 获取某租户的所有配置（主系统集成接口用）
     */
    public List<ConfigEntity> getTenantConfigs(Long tenantId) {
        return configRepository.findByTenantId(tenantId);
    }

    // ==================== 工具方法 ====================

    /**
     * 敏感信息脱敏：前6后4
     */
    public String maskSensitive(String value, boolean sensitive) {
        if (value == null || value.isEmpty()) return "";
        if (!sensitive) return value;
        if (value.equals("sk-placeholder") || value.equals("placeholder")) return "未配置";
        if (value.length() <= 10) return "****";
        return value.substring(0, 6) + "****" + value.substring(value.length() - 4);
    }

    /**
     * 判断子管理员是否有权修改某配置项
     */
    public boolean isTenantAllowed(String key) {
        if (TENANT_ALLOWED_KEYS.contains(key)) return true;
        return key != null && key.matches(
                "llm\\.(deepseek|qwen|wenxin|zhipu|moonshot|yi|mimo)\\.(api-key|secret-key|api-url|model|temperature|max-tokens)");
    }
}
