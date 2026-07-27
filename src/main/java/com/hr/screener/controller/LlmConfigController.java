package com.hr.screener.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.hr.screener.config.ConfigService;
import com.hr.screener.llm.LlmProviderConfig;
import com.hr.screener.llm.MultiLlmService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * LLM配置管理接口
 */
@RestController
@RequestMapping("/api/llm")
public class LlmConfigController {

    private final LlmProviderConfig config;
    private final MultiLlmService llmService;
    private final ConfigService configService;

    public LlmConfigController(LlmProviderConfig config, MultiLlmService llmService,
                               ConfigService configService) {
        this.config = config;
        this.llmService = llmService;
        this.configService = configService;
    }

    /**
     * 获取所有提供商及其配置状态
     */
    @GetMapping("/providers")
    public List<Map<String, Object>> getProviders() {
        List<Map<String, Object>> providers = new ArrayList<>();
        
        addProviderWithStatus(providers, "deepseek", "DeepSeek");
        addProviderWithStatus(providers, "qwen", "通义千问");
        addProviderWithStatus(providers, "wenxin", "文心一言");
        addProviderWithStatus(providers, "zhipu", "智谱AI");
        addProviderWithStatus(providers, "moonshot", "月之暗面(Kimi)");
        addProviderWithStatus(providers, "yi", "零一万物");
        addProviderWithStatus(providers, "mimo", "mimo");
        
        return providers;
    }

    private void addProviderWithStatus(List<Map<String, Object>> providers, String code, String name) {
        LlmProviderConfig.ProviderConfig cfg = llmService.getEffectiveProviderConfig(code);
        Map<String, Object> provider = new LinkedHashMap<>();
        provider.put("code", code);
        provider.put("name", name);
        provider.put("model", cfg.getModel());
        provider.put("apiUrl", cfg.getApiUrl());
        provider.put("temperature", cfg.getTemperature());
        provider.put("maxTokens", cfg.getMaxTokens());
        provider.put("isDefault", code.equalsIgnoreCase(llmService.getEffectiveDefaultProvider()));
        
        // 检查API Key是否配置
        boolean configured = cfg.getApiKey() != null 
            && !cfg.getApiKey().isEmpty() 
            && !cfg.getApiKey().equals("sk-placeholder")
            && !cfg.getApiKey().equals("placeholder");
        
        provider.put("configured", configured);
        provider.put("available", String.valueOf(configured));
        
        // 隐藏API Key，只显示前6位和后4位
        if (configured && cfg.getApiKey().length() > 10) {
            String key = cfg.getApiKey();
            provider.put("apiKeyPreview", key.substring(0, 6) + "****" + key.substring(key.length() - 4));
        } else {
            provider.put("apiKeyPreview", "未配置");
        }
        
        providers.add(provider);
    }

    /**
     * 测试API Key是否有效
     */
    @PostMapping("/test/{provider}")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<Map<String, Object>> testProvider(@PathVariable String provider) {
        Map<String, Object> result = new HashMap<>();
        
        try {
            // 尝试调用API
            String response = llmService.chat(provider, "你好", "请回复'OK'");
            
            result.put("success", true);
            result.put("message", "API Key有效");
            result.put("response", response.length() > 100 ? response.substring(0, 100) + "..." : response);
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "API调用失败: " + e.getMessage());
        }
        
        return ResponseEntity.ok(result);
    }

    /**
     * 更新提供商配置（持久化到当前租户，运行时立即生效）
     */
    @PutMapping("/config/{provider}")
    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<Map<String, Object>> updateApiKey(
            @PathVariable String provider,
            @RequestBody Map<String, String> body) {
        
        Map<String, Object> result = new HashMap<>();
        String normalized = provider.toLowerCase(Locale.ROOT);
        if (getProviderConfig(normalized) == null) {
            result.put("success", false);
            result.put("message", "不支持的提供商: " + provider);
            return ResponseEntity.badRequest().body(result);
        }
        
        String displayName = providerName(normalized);
        Map<String, String> fieldToSuffix = new LinkedHashMap<>();
        fieldToSuffix.put("apiKey", "api-key");
        fieldToSuffix.put("apiUrl", "api-url");
        fieldToSuffix.put("model", "model");
        fieldToSuffix.put("temperature", "temperature");
        fieldToSuffix.put("maxTokens", "max-tokens");
        if ("wenxin".equals(normalized)) fieldToSuffix.put("secretKey", "secret-key");

        int saved = 0;
        for (Map.Entry<String, String> entry : fieldToSuffix.entrySet()) {
            String value = body.get(entry.getKey());
            if (value == null || value.isBlank() || value.contains("****")) continue;
            String label = switch (entry.getKey()) {
                case "apiKey" -> "API Key";
                case "apiUrl" -> "API 地址";
                case "model" -> "模型名称";
                case "temperature" -> "温度";
                case "maxTokens" -> "最大 Token";
                case "secretKey" -> "Secret Key";
                default -> entry.getKey();
            };
            if (configService.setTenantConfig("llm." + normalized + "." + entry.getValue(),
                    value.trim(), displayName + " " + label)) saved++;
        }

        result.put("success", saved > 0);
        result.put("saved", saved);
        result.put("message", saved > 0 ? "模型配置已保存并立即生效" : "没有可保存的变更");
        
        return ResponseEntity.ok(result);
    }

    @PutMapping("/default/{provider}")
    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<Map<String, Object>> setDefaultProvider(@PathVariable String provider) {
        String normalized = provider.toLowerCase(Locale.ROOT);
        if (getProviderConfig(normalized) == null) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "不支持的提供商"));
        }
        boolean saved = configService.setTenantConfig("llm.default.provider", normalized, "默认 LLM 提供商");
        return ResponseEntity.ok(Map.of("success", saved,
                "message", saved ? "默认模型已更新" : "默认模型更新失败"));
    }

    private String providerName(String provider) {
        return switch (provider) {
            case "deepseek" -> "DeepSeek";
            case "qwen" -> "通义千问";
            case "wenxin" -> "文心一言";
            case "zhipu" -> "智谱AI";
            case "moonshot" -> "月之暗面";
            case "yi" -> "零一万物";
            case "mimo" -> "mimo";
            default -> provider;
        };
    }

    private LlmProviderConfig.ProviderConfig getProviderConfig(String provider) {
        switch (provider.toLowerCase()) {
            case "deepseek": return config.getDeepseek();
            case "qwen": return config.getQwen();
            case "wenxin": return config.getWenxin();
            case "zhipu": return config.getZhipu();
            case "moonshot": return config.getMoonshot();
            case "yi": return config.getYi();
            case "mimo": return config.getMimo();
            default: return null;
        }
    }
}
