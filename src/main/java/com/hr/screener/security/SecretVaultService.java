package com.hr.screener.security;

import com.hr.screener.audit.AuditService;
import com.hr.screener.config.ConfigEntity;
import com.hr.screener.config.ConfigRepository;
import com.hr.screener.config.ConfigService;
import com.hr.screener.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 密钥管理服务 — 实现文档第 8 节"API Secret、Webhook Secret 和回调 AES Key 进入密钥管理，不返回原值"。
 *
 * <p>设计要点：
 * <ul>
 *   <li>敏感密钥（API Secret / Webhook Secret / 回调 AES Key）落库前由 {@link CryptoService} 加密</li>
 *   <li>读取明文仅限服务内部（如调用外部 API 时），HTTP 接口返回必须脱敏</li>
 *   <li>密钥查询接口永不返回原值，仅返回脱敏串 + 是否已配置标记</li>
 *   <li>写密钥时不读取旧值（防止覆盖时回显）</li>
 *   <li>所有读写操作记录审计日志（由调用方接入 AuditService）</li>
 * </ul>
 *
 * <p>覆盖密钥范围（与 {@link ConfigService#SENSITIVE_KEYS} 对齐）：
 * <ul>
 *   <li>LLM API Key（deepseek / qwen / wenxin / zhipu / moonshot / yi / mimo）</li>
 *   <li>简道云：app-secret / webhook-secret</li>
 *   <li>钉钉：app-key / app-secret / callback-token / callback-aes-key</li>
 *   <li>邮件：mail.imap.password</li>
 * </ul>
 */
@Service
public class SecretVaultService {

    private static final Logger log = LoggerFactory.getLogger(SecretVaultService.class);

    /** 密钥存储前缀，区分明文配置与加密密钥 */
    public static final String ENCRYPTED_PREFIX = "enc:v1:";

    /** 默认脱敏占位符，用于未配置场景 */
    public static final String NOT_CONFIGURED_MASK = "未配置";

    private final ConfigRepository configRepository;
    private final CryptoService cryptoService;
    private final AuditService auditService;

    public SecretVaultService(ConfigRepository configRepository, CryptoService cryptoService,
                              AuditService auditService) {
        this.configRepository = configRepository;
        this.cryptoService = cryptoService;
        this.auditService = auditService;
    }

    // ==================== 写入密钥 ====================

    /**
     * 保存租户级密钥（加密后落库）。
     *
     * <p>写入时不读取旧值，防止覆盖时回显原值。
     *
     * @param key          配置键（必须在 SENSITIVE_KEYS 白名单内）
     * @param plaintext    密钥明文
     * @param description  描述
     * @return true 表示保存成功
     */
    @Transactional
    public boolean storeTenantSecret(String key, String plaintext, String description) {
        if (!ConfigService.SENSITIVE_KEYS.contains(key)) {
            log.warn("拒绝写入非白名单密钥: key={}", key);
            return false;
        }
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            log.warn("写入租户密钥失败：无租户上下文, key={}", key);
            return false;
        }
        return doStore(tenantId, key, plaintext, description);
    }

    /**
     * 保存全局密钥（主系统下发，加密后落库）。
     */
    @Transactional
    public boolean storeGlobalSecret(String key, String plaintext, String description) {
        if (!ConfigService.SENSITIVE_KEYS.contains(key)) {
            log.warn("拒绝写入非白名单密钥: key={}", key);
            return false;
        }
        return doStore(null, key, plaintext, description);
    }

    private boolean doStore(Long tenantId, String key, String plaintext, String description) {
        try {
            String encrypted = plaintext == null || plaintext.isEmpty()
                    ? null
                    : ENCRYPTED_PREFIX + cryptoService.encrypt(plaintext);

            ConfigEntity entity;
            if (tenantId != null) {
                entity = configRepository.findByTenantIdAndConfigKey(tenantId, key)
                        .orElseGet(() -> new ConfigEntity(tenantId, key, encrypted, "SECRET", true, description));
            } else {
                entity = configRepository.findByTenantIdIsNullAndConfigKey(key)
                        .orElseGet(() -> new ConfigEntity(null, key, encrypted, "SECRET", true, description));
            }
            // 直接覆盖原值，不读取
            entity.setConfigValue(encrypted);
            entity.setSecret(true);
            entity.setConfigType("SECRET");
            if (description != null) entity.setDescription(description);
            configRepository.save(entity);

            log.info("密钥已加密保存: key={}, tenantId={}, masked={}", key, tenantId, maskForLog(plaintext));

            // 审计：密钥写入/轮换（不记录原值）
            String operatorName = "system";
            try {
                Object username = cn.dev33.satoken.stp.StpUtil.getSession().get("username");
                if (username instanceof String s) operatorName = s;
            } catch (Exception ignored) { }
            auditService.recordSecretUpdate(key, true, operatorName);
            return true;
        } catch (Exception e) {
            log.error("保存密钥失败: key={}, tenantId={}", key, tenantId, e);
            auditService.recordSecretUpdate(key, false, "unknown");
            return false;
        }
    }

    // ==================== 读取密钥 ====================

    /**
     * 读取密钥明文（仅服务内部使用，禁止直接返回给 HTTP 客户端）。
     *
     * <p>优先级：租户配置 > 全局配置 > 默认值。
     *
     * @param key          配置键
     * @param defaultValue 默认值（明文）
     * @return 解密后的密钥明文
     */
    public String getSecret(String key, String defaultValue) {
        Long tenantId = TenantContext.getTenantId();

        if (tenantId != null) {
            Optional<ConfigEntity> tenantConfig = configRepository.findByTenantIdAndConfigKey(tenantId, key);
            if (tenantConfig.isPresent() && tenantConfig.get().getConfigValue() != null) {
                String plaintext = decryptIfNeeded(tenantConfig.get().getConfigValue(), defaultValue);
                recordSecretAccessAudit(key);
                return plaintext;
            }
        }

        Optional<ConfigEntity> globalConfig = configRepository.findByTenantIdIsNullAndConfigKey(key);
        if (globalConfig.isPresent() && globalConfig.get().getConfigValue() != null) {
            String plaintext = decryptIfNeeded(globalConfig.get().getConfigValue(), defaultValue);
            recordSecretAccessAudit(key);
            return plaintext;
        }

        return defaultValue;
    }

    /**
     * 记录密钥读取审计（不记录原值）。
     */
    private void recordSecretAccessAudit(String key) {
        try {
            // 通过调用栈推断用途（简单实现：默认 "service-call"）
            auditService.recordSecretAccess(key, "service-call");
        } catch (Exception ignored) { }
    }

    /**
     * 严格只读租户自己的密钥（不回退全局），用于 Webhook 签名校验等安全敏感场景。
     */
    public String getTenantSecretStrict(String key, String defaultValue) {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) return defaultValue;
        return configRepository.findByTenantIdAndConfigKey(tenantId, key)
                .map(ConfigEntity::getConfigValue)
                .filter(v -> v != null)
                .map(v -> decryptIfNeeded(v, defaultValue))
                .orElse(defaultValue);
    }

    private String decryptIfNeeded(String storedValue, String fallback) {
        if (storedValue == null || storedValue.isEmpty()) return fallback;
        if (storedValue.startsWith(ENCRYPTED_PREFIX)) {
            String ciphertext = storedValue.substring(ENCRYPTED_PREFIX.length());
            try {
                return cryptoService.decrypt(ciphertext);
            } catch (Exception e) {
                log.warn("密钥解密失败，回退默认值: {}", e.getMessage());
                return fallback;
            }
        }
        // 兼容历史明文（迁移期）
        return storedValue;
    }

    // ==================== 接口层脱敏（永不返回原值） ====================

    /**
     * 构建密钥展示对象（HTTP 接口返回用）。
     *
     * <p>永远不返回原值，仅返回：
     * <ul>
     *   <li>key：配置键</li>
     *   <li>masked：脱敏串（如 sk-****xYz1）</li>
     *   <li>configured：是否已配置</li>
     *   <li>source：来源（tenant / global / default）</li>
     *   <li>updatedAt：最后更新时间</li>
     * </ul>
     */
    public Map<String, Object> buildSecretView(String key) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("key", key);
        view.put("sensitive", true);

        Long tenantId = TenantContext.getTenantId();
        ConfigEntity entity = null;
        String source = "default";

        if (tenantId != null) {
            Optional<ConfigEntity> tenantConfig = configRepository.findByTenantIdAndConfigKey(tenantId, key);
            if (tenantConfig.isPresent()) {
                entity = tenantConfig.get();
                source = "tenant";
            }
        }
        if (entity == null) {
            Optional<ConfigEntity> globalConfig = configRepository.findByTenantIdIsNullAndConfigKey(key);
            if (globalConfig.isPresent()) {
                entity = globalConfig.get();
                source = "global";
            }
        }

        view.put("source", source);
        view.put("configured", entity != null
                && entity.getConfigValue() != null
                && !entity.getConfigValue().isEmpty());

        // 脱敏：不返回原值，仅返回固定长度掩码
        view.put("masked", entity != null && entity.getConfigValue() != null
                && !entity.getConfigValue().isEmpty() ? maskForDisplay(key) : NOT_CONFIGURED_MASK);
        view.put("updatedAt", entity != null ? entity.getUpdatedAt() : null);

        return view;
    }

    /**
     * 批量构建密钥展示列表。
     */
    public java.util.List<Map<String, Object>> listSecretViews() {
        return ConfigService.SENSITIVE_KEYS.stream()
                .sorted()
                .map(this::buildSecretView)
                .collect(java.util.stream.Collectors.toList());
    }

    // ==================== 密钥校验 ====================

    /**
     * 校验密钥是否已配置（不返回原值，仅返回布尔）。
     */
    public boolean isConfigured(String key) {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId != null) {
            Optional<ConfigEntity> tenantConfig = configRepository.findByTenantIdAndConfigKey(tenantId, key);
            if (tenantConfig.isPresent() && tenantConfig.get().getConfigValue() != null
                    && !tenantConfig.get().getConfigValue().isEmpty()) {
                return true;
            }
        }
        return configRepository.findByTenantIdIsNullAndConfigKey(key)
                .map(ConfigEntity::getConfigValue)
                .filter(v -> v != null && !v.isEmpty())
                .isPresent();
    }

    /**
     * 校验传入的明文是否与已存储的密钥匹配（用于验证操作）。
     */
    public boolean matches(String key, String plaintextCandidate) {
        if (plaintextCandidate == null) return false;
        String stored = getSecret(key, null);
        return stored != null && constantTimeEquals(stored, plaintextCandidate);
    }

    // ==================== 私有辅助 ====================

    /**
     * 接口展示用的脱敏（按 key 类型定制掩码长度，固定 6+****+4）。
     */
    private String maskForDisplay(String key) {
        // 不读取原值，仅返回固定掩码避免侧信道泄露
        if (key == null) return "****";
        if (key.contains("api-key") || key.contains("app-key")) return "sk-****";
        if (key.contains("app-secret") || key.contains("webhook-secret")) return "sec-****";
        if (key.contains("callback-aes-key")) return "aes-****";
        if (key.contains("callback-token")) return "tok-****";
        if (key.contains("password")) return "pwd-****";
        return "****";
    }

    /**
     * 日志用的脱敏（前 2 后 2，中间 ****）。
     */
    private String maskForLog(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) return "<empty>";
        int len = plaintext.length();
        if (len <= 4) return "****";
        return plaintext.substring(0, 2) + "****" + plaintext.substring(len - 2);
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        if (a.length() != b.length()) return false;
        int r = 0;
        for (int i = 0; i < a.length(); i++) r |= a.charAt(i) ^ b.charAt(i);
        return r == 0;
    }
}
