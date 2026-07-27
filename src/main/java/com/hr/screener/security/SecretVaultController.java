package com.hr.screener.security;

import com.hr.screener.config.ConfigService;
import com.hr.screener.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 密钥管理接口 — 实现文档第 8 节"API Secret、Webhook Secret 和回调 AES Key 进入密钥管理，不返回原值"。
 *
 * <p>规则：
 * <ul>
 *   <li>GET 接口只返回脱敏串和"是否已配置"标记，永不返回原值</li>
 *   <li>POST/PUT 写入密钥时返回成功/失败，不回显原值</li>
 *   <li>所有写操作由 AuditService 记录审计（接入后）</li>
 *   <li>仅租户管理员可访问（由 Sa-Token 拦截器校验权限）</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/hr/secrets")
public class SecretVaultController {

    private static final Logger log = LoggerFactory.getLogger(SecretVaultController.class);

    private final SecretVaultService secretVaultService;

    public SecretVaultController(SecretVaultService secretVaultService) {
        this.secretVaultService = secretVaultService;
    }

    /**
     * 列出所有密钥（脱敏视图）。
     */
    @GetMapping
    public ResponseEntity<List<Map<String, Object>>> listSecrets() {
        return ResponseEntity.ok(secretVaultService.listSecretViews());
    }

    /**
     * 查询单个密钥（脱敏视图，不返回原值）。
     */
    @GetMapping("/{key}")
    public ResponseEntity<Map<String, Object>> getSecret(@PathVariable String key) {
        if (!ConfigService.SENSITIVE_KEYS.contains(key)) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(secretVaultService.buildSecretView(key));
    }

    /**
     * 检查密钥是否已配置。
     */
    @GetMapping("/{key}/configured")
    public ResponseEntity<Map<String, Object>> isConfigured(@PathVariable String key) {
        if (!ConfigService.SENSITIVE_KEYS.contains(key)) {
            return ResponseEntity.badRequest().build();
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("key", key);
        body.put("configured", secretVaultService.isConfigured(key));
        return ResponseEntity.ok(body);
    }

    /**
     * 写入租户密钥（不回显原值）。
     */
    @PostMapping("/{key}")
    public ResponseEntity<Map<String, Object>> storeSecret(
            @PathVariable String key,
            @RequestBody Map<String, String> body) {
        if (!ConfigService.SENSITIVE_KEYS.contains(key)) {
            return ResponseEntity.badRequest().body(Map.of("error", "非白名单密钥"));
        }
        String plaintext = body.get("value");
        String description = body.get("description");
        if (plaintext == null || plaintext.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "密钥值不能为空"));
        }

        boolean ok = secretVaultService.storeTenantSecret(key, plaintext, description);

        Long tenantId = TenantContext.getTenantId();
        log.info("密钥写入请求: key={}, tenantId={}, success={}", key, tenantId, ok);

        // 永不回显原值
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("key", key);
        resp.put("success", ok);
        resp.put("masked", ok ? "已更新" : "未更新");
        return ResponseEntity.ok(resp);
    }

    /**
     * 校验传入的密钥是否与已存储的密钥匹配（不返回原值，仅返回布尔）。
     * 用于管理员验证密钥是否正确配置。
     */
    @PostMapping("/{key}/verify")
    public ResponseEntity<Map<String, Object>> verifySecret(
            @PathVariable String key,
            @RequestBody Map<String, String> body) {
        if (!ConfigService.SENSITIVE_KEYS.contains(key)) {
            return ResponseEntity.badRequest().build();
        }
        String candidate = body.get("value");
        boolean matches = secretVaultService.matches(key, candidate);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("key", key);
        resp.put("matches", matches);
        return ResponseEntity.ok(resp);
    }
}
