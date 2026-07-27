package com.hr.screener.llm;

import com.hr.screener.config.ConfigService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MultiLlmServiceTest {
    @Test
    void runtimeAvailabilityUsesPersistedTenantApiKey() {
        LlmProviderConfig properties = new LlmProviderConfig();
        properties.getDeepseek().setApiKey("sk-placeholder");
        ConfigService configService = mock(ConfigService.class);
        when(configService.getString(anyString(), anyString())).thenAnswer(invocation -> invocation.getArgument(1));
        when(configService.getString("llm.deepseek.api-key", "sk-placeholder"))
                .thenReturn("sk-from-database");

        MultiLlmService service = new MultiLlmService(properties, configService);

        assertTrue(service.isProviderAvailable("deepseek"));
    }
}
