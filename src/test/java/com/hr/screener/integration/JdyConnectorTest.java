package com.hr.screener.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hr.screener.config.ConfigService;
import com.hr.screener.integration.connector.ConnectionTestResult;
import com.hr.screener.integration.connector.jdy.JdyConnector;
import com.hr.screener.jdy.JdyApiClient;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class JdyConnectorTest {

    @Test
    void advertisesOnlyTaskTypesWithAnExecutableWorker() {
        JdyConnector connector = new JdyConnector(mock(ConfigService.class), mock(JdyApiClient.class));

        assertEquals(Set.of("PULL_RESUME"), connector.capabilities());
    }

    @Test
    void connectionTestFailsBeforeCallingRemoteWhenRequiredConfigMissing() {
        ConfigService config = mock(ConfigService.class);
        when(config.getString("jdy.app-id", "")).thenReturn("");
        JdyApiClient client = mock(JdyApiClient.class);
        JdyConnector connector = new JdyConnector(config, client);

        ConnectionTestResult result = connector.test();

        assertFalse(result.success());
        verifyNoInteractions(client);
    }

    @Test
    void connectionTestReadsConfiguredResumeForm() throws Exception {
        ConfigService config = mock(ConfigService.class);
        when(config.getString("jdy.app-id", "")).thenReturn("app-1");
        when(config.getString("jdy.app-secret", "")).thenReturn("secret");
        when(config.getString("jdy.form.resume.entry-id", "")).thenReturn("entry-1");
        JdyApiClient client = mock(JdyApiClient.class);
        when(client.listFormData("entry-1", 1, 1))
                .thenReturn(new ObjectMapper().readTree("{\"code\":0,\"data\":[]}"));
        JdyConnector connector = new JdyConnector(config, client);

        ConnectionTestResult result = connector.test();

        assertTrue(result.success());
        verify(client).listFormData("entry-1", 1, 1);
    }
}
