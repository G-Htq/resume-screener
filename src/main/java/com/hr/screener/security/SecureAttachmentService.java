package com.hr.screener.security;

import com.hr.screener.audit.AuditService;
import com.hr.screener.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

/**
 * 安全附件服务 — 实现文档第 8 节"附件使用对象存储 key，访问时校验租户、业务关系和有效期后签发短期链接"。
 *
 * <p>设计：
 * <ul>
 *   <li>附件原文存储于对象存储（OSS/MinIO/S3），数据库仅存 storage_key</li>
 *   <li>下载需通过本服务签发的短期令牌（signed token）</li>
 *   <li>令牌绑定：tenantId + businessId + storageKey + 过期时间 + 签名</li>
 *   <li>签名算法：HMAC-SHA256，密钥从配置注入</li>
 *   <li>默认有效期 5 分钟，可配置</li>
 * </ul>
 *
 * <p>使用流程：
 * <ol>
 *   <li>业务层调用 {@link #issueDownloadToken} 签发令牌</li>
 *   <li>前端用令牌访问 /api/attachments/download?token=xxx</li>
 *   <li>下载端点调用 {@link #validateDownloadToken} 校验</li>
 *   <li>校验通过后从对象存储拉取文件返回</li>
 * </ol>
 */
@Service
public class SecureAttachmentService {

    private static final Logger log = LoggerFactory.getLogger(SecureAttachmentService.class);

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();

    private final byte[] signingKey;
    final Duration defaultTtl;
    private final AuditService auditService;

    public SecureAttachmentService(
            @Value("${app.security.attachment-signing-key:hr-attachment-signing-key}") String signingKey,
            @Value("${app.security.attachment-ttl-seconds:300}") long ttlSeconds,
            AuditService auditService) {
        this.signingKey = signingKey.getBytes(StandardCharsets.UTF_8);
        this.defaultTtl = Duration.ofSeconds(ttlSeconds);
        this.auditService = auditService;
    }

    /**
     * 签发短期下载令牌。
     *
     * @param tenantId   租户 ID（绑定，跨租户不可用）
     * @param businessId 业务 ID（如 resumeId / offerId）
     * @param storageKey 对象存储 key
     * @return 签发的令牌字符串
     */
    public String issueDownloadToken(Long tenantId, Long businessId, String storageKey) {
        return issueDownloadToken(tenantId, businessId, storageKey, defaultTtl);
    }

    /**
     * 签发短期下载令牌（指定有效期）。
     */
    public String issueDownloadToken(Long tenantId, Long businessId, String storageKey, Duration ttl) {
        long expiresAt = Instant.now().getEpochSecond() + ttl.getSeconds();
        String nonce = UUID.randomUUID().toString().replace("-", "");

        // payload = tenantId|businessId|storageKey|expiresAt|nonce
        String payload = buildPayload(tenantId, businessId, storageKey, expiresAt, nonce);
        String signature = sign(payload);

        // token = base64url(payload) + "." + base64url(signature)
        String encodedPayload = URL_ENCODER.encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        String encodedSignature = URL_ENCODER.encodeToString(signature.getBytes(StandardCharsets.UTF_8));

        log.debug("签发下载令牌: tenant={}, business={}, storageKey={}, expiresIn={}s",
                tenantId, businessId, storageKey, ttl.getSeconds());

        return encodedPayload + "." + encodedSignature;
    }

    /**
     * 校验下载令牌。
     *
     * @param token            待校验令牌
     * @param expectedTenantId 当前租户（从 TenantContext 获取）
     * @return 校验结果，null 表示校验失败
     */
    public TokenValidation validateDownloadToken(String token, Long expectedTenantId) {
        if (token == null || token.isEmpty()) {
            auditDownloadFailure(null, expectedTenantId, "令牌为空");
            return TokenValidation.failure("令牌为空");
        }

        String[] parts = token.split("\\.", 2);
        if (parts.length != 2) {
            auditDownloadFailure(token, expectedTenantId, "令牌格式错误");
            return TokenValidation.failure("令牌格式错误");
        }

        String payload;
        String signature;
        try {
            payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
            signature = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        } catch (Exception e) {
            auditDownloadFailure(token, expectedTenantId, "令牌解码失败");
            return TokenValidation.failure("令牌解码失败");
        }

        // 验签
        String expectedSignature = sign(payload);
        if (!constantTimeEquals(signature, expectedSignature)) {
            log.warn("令牌签名校验失败: {}", payload);
            auditDownloadFailure(payload, expectedTenantId, "令牌签名无效");
            return TokenValidation.failure("令牌签名无效");
        }

        // 解析 payload
        String[] fields = payload.split("\\|", 5);
        if (fields.length != 5) {
            auditDownloadFailure(payload, expectedTenantId, "令牌载荷格式错误");
            return TokenValidation.failure("令牌载荷格式错误");
        }

        try {
            Long tenantId = Long.parseLong(fields[0]);
            Long businessId = Long.parseLong(fields[1]);
            String storageKey = fields[2];
            long expiresAt = Long.parseLong(fields[3]);
            String nonce = fields[4];

            // 校验过期
            if (Instant.now().getEpochSecond() > expiresAt) {
                auditDownloadFailure(payload, expectedTenantId, "令牌已过期");
                return TokenValidation.failure("令牌已过期");
            }

            // 校验租户
            if (!tenantId.equals(expectedTenantId)) {
                log.warn("令牌租户不匹配: token={}, expected={}", tenantId, expectedTenantId);
                auditDownloadFailure(payload, expectedTenantId, "令牌租户不匹配");
                return TokenValidation.failure("令牌租户不匹配");
            }

            return TokenValidation.success(tenantId, businessId, storageKey, nonce);
        } catch (NumberFormatException e) {
            auditDownloadFailure(payload, expectedTenantId, "令牌载荷解析失败");
            return TokenValidation.failure("令牌载荷解析失败");
        }
    }

    /**
     * 审计下载失败（用于追踪异常下载尝试、令牌重放等）。
     */
    private void auditDownloadFailure(String payload, Long tenantId, String reason) {
        try {
            auditService.recordDownloadFailure("ATTACHMENT", null,
                    "download-token", reason);
        } catch (Exception ignored) { }
    }

    /**
     * 便捷方法：基于当前 TenantContext 签发令牌。
     */
    public String issueDownloadTokenForCurrentTenant(Long businessId, String storageKey) {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            throw new IllegalStateException("TenantContext not set");
        }
        return issueDownloadToken(tenantId, businessId, storageKey);
    }

    /**
     * 便捷方法：基于当前 TenantContext 校验令牌。
     */
    public TokenValidation validateDownloadTokenForCurrentTenant(String token) {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            return TokenValidation.failure("租户上下文未设置");
        }
        return validateDownloadToken(token, tenantId);
    }

    // ==================== 私有辅助 ====================

    private String buildPayload(Long tenantId, Long businessId, String storageKey,
                                 long expiresAt, String nonce) {
        return tenantId + "|" + businessId + "|" + storageKey + "|" + expiresAt + "|" + nonce;
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(signingKey, HMAC_ALGORITHM));
            byte[] hmac = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return URL_ENCODER.encodeToString(hmac);
        } catch (Exception e) {
            throw new SecurityException("令牌签名失败", e);
        }
    }

    /**
     * 常量时间比较，防止时序攻击。
     */
    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        if (a.length() != b.length()) return false;
        int result = 0;
        for (int i = 0; i < a.length(); i++) {
            result |= a.charAt(i) ^ b.charAt(i);
        }
        return result == 0;
    }

    /**
     * 令牌校验结果。
     */
    public static class TokenValidation {
        public final boolean valid;
        public final String errorMessage;
        public final Long tenantId;
        public final Long businessId;
        public final String storageKey;
        public final String nonce;

        private TokenValidation(boolean valid, String errorMessage,
                                Long tenantId, Long businessId,
                                String storageKey, String nonce) {
            this.valid = valid;
            this.errorMessage = errorMessage;
            this.tenantId = tenantId;
            this.businessId = businessId;
            this.storageKey = storageKey;
            this.nonce = nonce;
        }

        static TokenValidation success(Long tenantId, Long businessId, String storageKey, String nonce) {
            return new TokenValidation(true, null, tenantId, businessId, storageKey, nonce);
        }

        static TokenValidation failure(String message) {
            return new TokenValidation(false, message, null, null, null, null);
        }
    }
}
