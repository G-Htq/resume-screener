package com.hr.screener.config;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.annotation.SaMode;
import com.hr.screener.integration.connector.ConnectionTestResult;
import com.hr.screener.integration.connector.jdy.JdyConnector;
import com.hr.screener.llm.MultiLlmService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 租户配置管理接口
 *
 * 子管理员通过此接口管理本租户的配置（LLM Key、简道云对接等）。
 * 权限要求：TENANT_ADMIN
 *
 * 集成说明：
 * - 子管理员只能看到 TENANT_ALLOWED_KEYS 白名单中的配置项
 * - 敏感信息（API Key等）展示时脱敏，但可修改
 * - 配置修改后运行时立即生效（通过ConfigService读取）
 * - 主系统管理端有更高的权限，通过 IntegrationController 管理
 */
@Slf4j
@RestController
@RequestMapping("/api/tenant/config")
public class ConfigController {

    private final ConfigService configService;
    private final MultiLlmService llmService;
    private final JdyConnector jdyConnector;

    public ConfigController(ConfigService configService, MultiLlmService llmService,
                            JdyConnector jdyConnector) {
        this.configService = configService;
        this.llmService = llmService;
        this.jdyConnector = jdyConnector;
    }

    /**
     * 获取当前租户可管理的所有配置（脱敏显示）
     *
     * 返回示例：
     * [
     *   {
     *     "key": "llm.deepseek.api-key",
     *     "sensitive": true,
     *     "value": "sk-abc****xyz9",
     *     "configured": true,
     *     "source": "tenant",
     *     "description": "DeepSeek API密钥"
     *   }
     * ]
     */
    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping
    public ResponseEntity<List<Map<String, Object>>> getConfigs() {
        return ResponseEntity.ok(configService.getTenantConfigsForDisplay());
    }

    /**
     * 获取单个配置值（脱敏）
     */
    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/{key}")
    public ResponseEntity<Map<String, Object>> getConfig(@PathVariable String key) {
        if (!configService.isTenantAllowed(key)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", "无权访问该配置项"
            ));
        }

        List<Map<String, Object>> configs = configService.getTenantConfigsForDisplay();
        return configs.stream()
                .filter(c -> key.equals(c.get("key")))
                .findFirst()
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * 更新配置项（运行时生效，无需重启）
     *
     * 请求体：
     * {
     *   "value": "sk-new-api-key-value",
     *   "description": "DeepSeek API密钥（可选）"
     * }
     */
    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PutMapping("/{key}")
    public ResponseEntity<Map<String, Object>> updateConfig(
            @PathVariable String key,
            @RequestBody Map<String, String> body) {

        Map<String, Object> result = new HashMap<>();

        if (!configService.isTenantAllowed(key)) {
            result.put("success", false);
            result.put("message", "无权修改该配置项");
            return ResponseEntity.badRequest().body(result);
        }

        String value = body.get("value");
        if (value == null || value.isEmpty()) {
            result.put("success", false);
            result.put("message", "配置值不能为空");
            return ResponseEntity.badRequest().body(result);
        }

        String description = body.get("description");
        boolean success = configService.setTenantConfig(key, value, description);

        result.put("success", success);
        result.put("message", success ? "配置已更新，运行时生效" : "配置更新失败");
        result.put("maskedValue", configService.maskSensitive(value, ConfigService.SENSITIVE_KEYS.contains(key)));

        return ResponseEntity.ok(result);
    }

    /**
     * 测试LLM供应商连接
     *
     * POST /api/tenant/config/llm/test/deepseek
     */
    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/llm/test/{provider}")
    public ResponseEntity<Map<String, Object>> testLlm(@PathVariable String provider) {
        Map<String, Object> result = new HashMap<>();

        try {
            String response = llmService.chat(provider, "你好", "请回复'OK'");
            result.put("success", true);
            result.put("message", "连接成功");
            result.put("response", response.length() > 100
                    ? response.substring(0, 100) + "..." : response);
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "连接失败: " + e.getMessage());
        }

        return ResponseEntity.ok(result);
    }

    /**
     * 测试简道云API连接（需要先配置 jdy.app-id 和 jdy.app-secret）
     */
    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/jdy/test")
    public ResponseEntity<Map<String, Object>> testJdy() {
        ConnectionTestResult probe = jdyConnector.test();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", probe.success());
        result.put("message", probe.message());
        result.put("details", probe.details());
        return probe.success()
                ? ResponseEntity.ok(result)
                : ResponseEntity.badRequest().body(result);
    }
}
