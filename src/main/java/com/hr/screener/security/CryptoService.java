package com.hr.screener.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 加密服务 — 实现文档第 8 节"信封加密 + 标准化哈希"。
 *
 * <p>设计要点：
 * <ul>
 *   <li>对称加密：AES-256-GCM（机密性 + 完整性）</li>
 *   <li>主密钥从配置注入（app.security.data-key），生产环境应接入 KMS/Vault</li>
 *   <li>每条密文携带 12 字节随机 IV，Base64 编码后存储</li>
 *   <li>哈希：SHA-256 + 固定 salt，用于手机号/邮箱等字段的等值搜索</li>
 *   <li>密文格式：base64(iv || ciphertext || tag)</li>
 * </ul>
 *
 * <p>敏感字段（手机/邮箱/证件/薪酬/UnionID/OpenID）的存储策略：
 * <ul>
 *   <li>原值不落库，仅存储 {@code xxx_encrypted}（本服务加密）</li>
 *   <li>同时存储 {@code xxx_hash}（本服务标准化哈希），用于查询匹配</li>
 * </ul>
 */
@Service
public class CryptoService {

    private static final Logger log = LoggerFactory.getLogger(CryptoService.class);

    private static final String AES_ALGORITHM = "AES";
    private static final String AES_GCM = "AES/GCM/NoPadding";
    private static final int GCM_TAG_BITS = 128;
    private static final int GCM_IV_BYTES = 12;
    private static final String HASH_ALGORITHM = "SHA-256";

    private static final Base64.Encoder B64_ENCODER = Base64.getEncoder();
    private static final Base64.Decoder B64_DECODER = Base64.getDecoder();

    private final SecretKeySpec dataKey;
    private final byte[] hashSalt;
    private final SecureRandom random = new SecureRandom();

    public CryptoService(@Value("${app.security.data-key:}") String dataKeyHex,
                         @Value("${app.security.hash-salt:hr-screener-default-salt}") String hashSalt) {
        this.dataKey = deriveKey(dataKeyHex);
        this.hashSalt = hashSalt.getBytes(StandardCharsets.UTF_8);
        log.info("CryptoService initialized: keyBits={}, hashSaltLen={}",
                dataKey.getEncoded().length * 8, this.hashSalt.length);
    }

    // ==================== 加密 / 解密 ====================

    /**
     * AES-GCM 加密。返回 base64(iv || ciphertext || tag)。
     */
    public String encrypt(String plaintext) {
        if (plaintext == null) return null;
        if (plaintext.isEmpty()) return "";
        try {
            byte[] iv = new byte[GCM_IV_BYTES];
            random.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(AES_GCM);
            cipher.init(Cipher.ENCRYPT_MODE, dataKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            // iv || ciphertext(含tag)
            byte[] combined = new byte[iv.length + ciphertext.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(ciphertext, 0, combined, iv.length, ciphertext.length);

            return B64_ENCODER.encodeToString(combined);
        } catch (Exception e) {
            throw new SecurityException("加密失败", e);
        }
    }

    /**
     * AES-GCM 解密。
     */
    public String decrypt(String ciphertextB64) {
        if (ciphertextB64 == null) return null;
        if (ciphertextB64.isEmpty()) return "";
        try {
            byte[] combined = B64_DECODER.decode(ciphertextB64);
            if (combined.length <= GCM_IV_BYTES) {
                throw new IllegalArgumentException("密文长度不足");
            }
            byte[] iv = new byte[GCM_IV_BYTES];
            byte[] ciphertext = new byte[combined.length - GCM_IV_BYTES];
            System.arraycopy(combined, 0, iv, 0, GCM_IV_BYTES);
            System.arraycopy(combined, GCM_IV_BYTES, ciphertext, 0, ciphertext.length);

            Cipher cipher = Cipher.getInstance(AES_GCM);
            cipher.init(Cipher.DECRYPT_MODE, dataKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] plaintext = cipher.doFinal(ciphertext);
            return new String(plaintext, StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("解密失败: {}", e.getMessage());
            throw new SecurityException("解密失败", e);
        }
    }

    // ==================== 哈希 ====================

    /**
     * 标准化哈希（SHA-256 + salt），用于手机号/邮箱等值搜索。
     * 先对输入做标准化（去空格、转小写），再哈希。
     */
    public String hash(String value) {
        if (value == null) return null;
        String normalized = normalize(value);
        try {
            MessageDigest md = MessageDigest.getInstance(HASH_ALGORITHM);
            md.update(hashSalt);
            byte[] digest = md.digest(normalized.getBytes(StandardCharsets.UTF_8));
            return bytesToHex(digest);
        } catch (Exception e) {
            throw new SecurityException("哈希失败", e);
        }
    }

    /**
     * 校验输入值是否匹配给定哈希。
     */
    public boolean matchesHash(String value, String hash) {
        if (value == null || hash == null) return false;
        return hash.equals(hash(value));
    }

    // ==================== 脱敏展示 ====================

    /**
     * 脱敏展示：保留首尾字符，中间用 * 替换。
     * 手机号（11位）：138****1234（前3后4）
     * 邮箱：a***@example.com
     * 证件号（15-18位）：110***********1234（前3后4）
     */
    public String mask(String value) {
        if (value == null || value.isEmpty()) return value;
        int len = value.length();
        if (len <= 2) return "*".repeat(len);
        if (len <= 6) return value.charAt(0) + "*".repeat(len - 2) + value.charAt(len - 1);

        // 邮箱特殊处理
        int atIdx = value.indexOf('@');
        if (atIdx > 0) {
            String local = value.substring(0, atIdx);
            String domain = value.substring(atIdx);
            if (local.length() <= 1) return local + domain;
            return local.charAt(0) + "***" + domain;
        }

        // 手机号 / 证件号：保留前3后4（与文档示例一致）
        int keepHead = 3;
        int keepTail = 4;
        if (len < keepHead + keepTail) {
            // 长度不足以保留前3后4，退化为对称脱敏
            int keep = Math.min(3, len / 3);
            String head = value.substring(0, keep);
            String tail = value.substring(len - keep);
            return head + "*".repeat(len - 2 * keep) + tail;
        }
        String head = value.substring(0, keepHead);
        String tail = value.substring(len - keepTail);
        return head + "*".repeat(len - keepHead - keepTail) + tail;
    }

    // ==================== 私有辅助 ====================

    /**
     * 从配置的主密钥（hex 或 raw）派生 AES-256 密钥。
     * 若配置为空，使用默认开发密钥（仅限开发环境）。
     */
    private SecretKeySpec deriveKey(String configured) {
        byte[] keyBytes;
        if (configured != null && !configured.isBlank()) {
            if (configured.length() == 64) {
                // 256-bit hex
                keyBytes = hexToBytes(configured);
            } else {
                // raw string → SHA-256 → 32 bytes
                try {
                    MessageDigest md = MessageDigest.getInstance(HASH_ALGORITHM);
                    keyBytes = md.digest(configured.getBytes(StandardCharsets.UTF_8));
                } catch (Exception e) {
                    throw new SecurityException("密钥派生失败", e);
                }
            }
        } else {
            // 默认开发密钥：仅限开发环境，生产必须配置 app.security.data-key
            log.warn("使用默认开发密钥，生产环境必须配置 app.security.data-key");
            keyBytes = new byte[32];
            System.arraycopy("hr-screener-dev-key-do-not-use-in-prod".getBytes(StandardCharsets.UTF_8),
                    0, keyBytes, 0, 32);
        }
        return new SecretKeySpec(keyBytes, AES_ALGORITHM);
    }

    /**
     * 标准化：去空格、转小写（用于手机号/邮箱哈希前处理）。
     */
    private static String normalize(String value) {
        return value.replaceAll("\\s+", "").toLowerCase();
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b & 0xFF));
        }
        return sb.toString();
    }

    private static byte[] hexToBytes(String hex) {
        int len = hex.length();
        byte[] result = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            result[i / 2] = (byte) ((Character.digit(hex.charAt(i), 16) << 4)
                    + Character.digit(hex.charAt(i + 1), 16));
        }
        return result;
    }
}
