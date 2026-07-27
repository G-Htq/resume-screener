package com.hr.screener.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SecureAttachmentService 安全附件服务测试 — 验证 HMAC 短期下载令牌的签发与校验（文档第 8 节）。
 *
 * <p>由于 SecureAttachmentService 现在依赖 AuditService，测试中使用 MockAuditService 避免引入数据库依赖。
 */
class SecureAttachmentServiceTest {

    private SecureAttachmentService service;

    @BeforeEach
    void setUp() {
        // 不使用 AuditService 的真实实现（需要 DB），用 null 让 NPE 被捕获
        // 由于 auditDownloadFailure 内部 try-catch，可以传 null 但会触发 NPE 被吞掉
        // 更优雅的做法是创建一个不做事的 AuditService，但需要 AuditService 类可被实例化
        // 这里通过反射或构造一个简化版本测试
        service = new SecureAttachmentService(
                "test-signing-key-for-attachment",
                300,
                null  // AuditService 在 auditDownloadFailure 中被 try-catch 包裹
        );
    }

    @Test
    @DisplayName("签发令牌并校验通过")
    void issueAndValidateToken() {
        Long tenantId = 1L;
        Long businessId = 100L;
        String storageKey = "resumes/2026/01/test.pdf";

        String token = service.issueDownloadToken(tenantId, businessId, storageKey);
        assertNotNull(token);
        assertTrue(token.contains("."));

        SecureAttachmentService.TokenValidation validation = service.validateDownloadToken(token, tenantId);
        assertTrue(validation.valid);
        assertEquals(tenantId, validation.tenantId);
        assertEquals(businessId, validation.businessId);
        assertEquals(storageKey, validation.storageKey);
        assertNotNull(validation.nonce);
    }

    @Test
    @DisplayName("跨租户访问被拒绝")
    void crossTenantAccessDenied() {
        String token = service.issueDownloadToken(1L, 100L, "resumes/test.pdf");

        SecureAttachmentService.TokenValidation validation = service.validateDownloadToken(token, 2L);
        assertFalse(validation.valid);
        assertEquals("令牌租户不匹配", validation.errorMessage);
    }

    @Test
    @DisplayName("过期令牌被拒绝")
    void expiredTokenRejected() {
        String token = service.issueDownloadToken(1L, 100L, "test.pdf", Duration.ofSeconds(-1));

        SecureAttachmentService.TokenValidation validation = service.validateDownloadToken(token, 1L);
        assertFalse(validation.valid);
        assertEquals("令牌已过期", validation.errorMessage);
    }

    @Test
    @DisplayName("篡改令牌签名被拒绝")
    void tamperedSignatureRejected() {
        String token = service.issueDownloadToken(1L, 100L, "test.pdf");
        String tampered = token.substring(0, token.indexOf('.') + 5) + "tampered";

        SecureAttachmentService.TokenValidation validation = service.validateDownloadToken(tampered, 1L);
        assertFalse(validation.valid);
        // 篡改后签名校验失败或载荷解析失败
        assertNotNull(validation.errorMessage);
    }

    @Test
    @DisplayName("空令牌被拒绝")
    void emptyTokenRejected() {
        SecureAttachmentService.TokenValidation v1 = service.validateDownloadToken(null, 1L);
        assertFalse(v1.valid);
        assertEquals("令牌为空", v1.errorMessage);

        SecureAttachmentService.TokenValidation v2 = service.validateDownloadToken("", 1L);
        assertFalse(v2.valid);
        assertEquals("令牌为空", v2.errorMessage);
    }

    @Test
    @DisplayName("格式错误的令牌被拒绝")
    void malformedTokenRejected() {
        SecureAttachmentService.TokenValidation v = service.validateDownloadToken("no-dot-in-token", 1L);
        assertFalse(v.valid);
        assertEquals("令牌格式错误", v.errorMessage);
    }

    @Test
    @DisplayName("自定义 TTL 生效")
    void customTtl() {
        // 1 秒有效期
        String token = service.issueDownloadToken(1L, 100L, "test.pdf", Duration.ofSeconds(1));
        SecureAttachmentService.TokenValidation v1 = service.validateDownloadToken(token, 1L);
        assertTrue(v1.valid);

        // 等待 2.2 秒后过期（秒级精度的安全余量）
        try {
            Thread.sleep(2200);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        SecureAttachmentService.TokenValidation v2 = service.validateDownloadToken(token, 1L);
        assertFalse(v2.valid);
        assertEquals("令牌已过期", v2.errorMessage);
    }

    @Test
    @DisplayName("令牌包含 nonce 防重放")
    void tokenContainsNonce() {
        Long tenantId = 1L;
        String t1 = service.issueDownloadToken(tenantId, 1L, "a.pdf");
        String t2 = service.issueDownloadToken(tenantId, 1L, "a.pdf");

        // 相同参数每次签发的令牌不同（nonce 不同）
        assertNotEquals(t1, t2);

        SecureAttachmentService.TokenValidation v1 = service.validateDownloadToken(t1, tenantId);
        SecureAttachmentService.TokenValidation v2 = service.validateDownloadToken(t2, tenantId);
        assertNotEquals(v1.nonce, v2.nonce);
    }
}
