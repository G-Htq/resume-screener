package com.hr.screener.config;

import com.hr.screener.llm.MultiLlmService;
import com.hr.screener.integration.connector.ConnectionTestResult;
import com.hr.screener.integration.connector.jdy.JdyConnector;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConfigControllerJdyTest {

    @Test
    void delegatesToTheLiveJdyConnectorProbe() {
        ConfigService config = mock(ConfigService.class);
        JdyConnector connector = mock(JdyConnector.class);
        when(connector.test()).thenReturn(ConnectionTestResult.failure("remote denied", Map.of()));
        ConfigController controller = new ConfigController(
                config, mock(MultiLlmService.class), connector);

        ResponseEntity<Map<String, Object>> response = controller.testJdy();

        assertFalse((Boolean) response.getBody().get("success"));
        verify(connector).test();
    }
}
