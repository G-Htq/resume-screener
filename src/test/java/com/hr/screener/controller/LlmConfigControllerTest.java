package com.hr.screener.controller;

import com.hr.screener.config.ConfigService;
import com.hr.screener.llm.LlmProviderConfig;
import com.hr.screener.llm.MultiLlmService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LlmConfigControllerTest {

    @Test
    void providerStatusUsesPersistedTenantConfiguration() {
        LlmProviderConfig properties = new LlmProviderConfig();
        properties.getDeepseek().setApiKey("sk-placeholder");
        properties.getDeepseek().setApiUrl("https://default.example/v1/chat/completions");
        properties.getDeepseek().setModel("deepseek-chat");

        ConfigService configService = mock(ConfigService.class);
        when(configService.getString(anyString(), anyString())).thenAnswer(invocation -> invocation.getArgument(1));
        when(configService.getString("llm.deepseek.api-key", "sk-placeholder"))
                .thenReturn("sk-persisted-1234567890");

        MultiLlmService llmService = new MultiLlmService(properties, configService);
        LlmConfigController controller = new LlmConfigController(properties, llmService, configService);

        List<Map<String, Object>> providers = controller.getProviders();
        Map<String, Object> deepseek = providers.stream()
                .filter(item -> "deepseek".equals(item.get("code")))
                .findFirst().orElseThrow();

        assertTrue((Boolean) deepseek.get("configured"));
        assertEquals("sk-per****7890", deepseek.get("apiKeyPreview"));
    }

    @Test
    void updateProviderPersistsAllEditableFields() {
        LlmProviderConfig properties = new LlmProviderConfig();
        ConfigService configService = mock(ConfigService.class);
        when(configService.setTenantConfig(anyString(), anyString(), anyString())).thenReturn(true);
        MultiLlmService llmService = new MultiLlmService(properties, configService);
        LlmConfigController controller = new LlmConfigController(properties, llmService, configService);

        controller.updateApiKey("deepseek", Map.of(
                "apiKey", "sk-new",
                "apiUrl", "https://gateway.example/v1/chat/completions",
                "model", "deepseek-v3",
                "temperature", "0.3",
                "maxTokens", "8192"
        ));

        verify(configService).setTenantConfig("llm.deepseek.api-key", "sk-new", "DeepSeek API Key");
        verify(configService).setTenantConfig("llm.deepseek.api-url", "https://gateway.example/v1/chat/completions", "DeepSeek API 地址");
        verify(configService).setTenantConfig("llm.deepseek.model", "deepseek-v3", "DeepSeek 模型名称");
        verify(configService).setTenantConfig("llm.deepseek.temperature", "0.3", "DeepSeek 温度");
        verify(configService).setTenantConfig("llm.deepseek.max-tokens", "8192", "DeepSeek 最大 Token");
    }
}
