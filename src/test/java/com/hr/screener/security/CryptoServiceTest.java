package com.hr.screener.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CryptoService 加密服务测试 — 验证 AES-256-GCM 加密/解密、SHA-256 哈希、脱敏功能（文档第 8 节）。
 */
class CryptoServiceTest {

    private CryptoService cryptoService;

    @BeforeEach
    void setUp() {
        // 使用测试密钥（256-bit hex）
        cryptoService = new CryptoService(
                "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff",
                "test-salt-for-hashing"
        );
    }

    @Test
    @DisplayName("加密后能正确解密还原")
    void encryptDecryptRoundTrip() {
        String plaintext = "13800138000";
        String ciphertext = cryptoService.encrypt(plaintext);

        assertNotNull(ciphertext);
        assertNotEquals(plaintext, ciphertext);
        assertEquals(plaintext, cryptoService.decrypt(ciphertext));
    }

    @Test
    @DisplayName("相同明文每次加密产生不同密文（随机 IV）")
    void differentCiphertextForSamePlaintext() {
        String plaintext = "test@example.com";
        String c1 = cryptoService.encrypt(plaintext);
        String c2 = cryptoService.encrypt(plaintext);
        assertNotEquals(c1, c2, "随机 IV 应导致不同密文");
        assertEquals(plaintext, cryptoService.decrypt(c1));
        assertEquals(plaintext, cryptoService.decrypt(c2));
    }

    @Test
    @DisplayName("空值和 null 安全处理")
    void handlesNullAndEmpty() {
        assertNull(cryptoService.encrypt(null));
        assertEquals("", cryptoService.encrypt(""));
        assertNull(cryptoService.decrypt(null));
        assertEquals("", cryptoService.decrypt(""));
    }

    @Test
    @DisplayName("哈希：相同标准化输入产生相同哈希")
    void hashIsStableForNormalizedInput() {
        String h1 = cryptoService.hash("13800138000");
        String h2 = cryptoService.hash("138 0013 8000"); // 带空格
        String h3 = cryptoService.hash("13800138000");
        assertEquals(h1, h2, "空格应被标准化");
        assertEquals(h1, h3, "相同输入哈希应一致");
    }

    @Test
    @DisplayName("哈希：大小写不敏感（邮箱场景）")
    void hashIsCaseInsensitive() {
        String h1 = cryptoService.hash("User@Example.COM");
        String h2 = cryptoService.hash("user@example.com");
        assertEquals(h1, h2, "邮箱大小写应被标准化");
    }

    @Test
    @DisplayName("matchesHash 校验输入与哈希是否匹配")
    void matchesHash() {
        String hash = cryptoService.hash("13800138000");
        assertTrue(cryptoService.matchesHash("13800138000", hash));
        assertTrue(cryptoService.matchesHash("138 0013 8000", hash)); // 标准化后匹配
        assertFalse(cryptoService.matchesHash("13900139000", hash));
        assertFalse(cryptoService.matchesHash(null, hash));
        assertFalse(cryptoService.matchesHash("13800138000", null));
    }

    @Test
    @DisplayName("脱敏：手机号保留前3后4")
    void maskPhone() {
        assertEquals("138****8000", cryptoService.mask("13800138000"));
    }

    @Test
    @DisplayName("脱敏：邮箱保留首字符和域名")
    void maskEmail() {
        assertEquals("z***@example.com", cryptoService.mask("zhangsan@example.com"));
    }

    @Test
    @DisplayName("脱敏：短值全部掩码")
    void maskShortValue() {
        assertEquals("**", cryptoService.mask("ab"));
        assertEquals("a*c", cryptoService.mask("abc"));
    }

    @Test
    @DisplayName("脱敏：null 和空值安全处理")
    void maskNullAndEmpty() {
        assertNull(cryptoService.mask(null));
        assertEquals("", cryptoService.mask(""));
    }

    @Test
    @DisplayName("解密失败抛出 SecurityException")
    void decryptInvalidCiphertextThrows() {
        assertThrows(SecurityException.class, () -> cryptoService.decrypt("invalid-base64!!"));
    }

    @Test
    @DisplayName("解密被篡改的密文失败（GCM 完整性校验）")
    void decryptTamperedCiphertextFails() {
        String ciphertext = cryptoService.encrypt("secret");
        // 篡改密文最后一个字符
        String tampered = ciphertext.substring(0, ciphertext.length() - 2) + "XX";
        assertThrows(SecurityException.class, () -> cryptoService.decrypt(tampered));
    }
}
