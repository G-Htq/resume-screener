package com.hr.screener.integration;

import com.hr.screener.integration.api.ConnectorController;
import com.hr.screener.integration.connector.ConnectionTestResult;
import com.hr.screener.integration.connector.ConnectorRegistry;
import com.hr.screener.integration.connector.ExternalConnector;
import com.hr.screener.integration.model.IntegrationSyncTask;
import com.hr.screener.integration.service.IntegrationTaskService;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ConnectorControllerTest {

    @Test
    void listsRegisteredConnectorsAndCapabilities() {
        ExternalConnector jdy = connector("JIANDAOYUN", Set.of("PULL_RESUME", "WEBHOOK_RESUME"));
        ExternalConnector dingTalk = connector("DINGTALK", Set.of("ORG_SYNC", "NOTIFICATION"));
        ConnectorRegistry registry = new ConnectorRegistry(List.of(jdy, dingTalk));
        ConnectorController controller = new ConnectorController(registry, mock(IntegrationTaskService.class));

        List<Map<String, Object>> result = controller.list();

        assertEquals(2, result.size());
        assertTrue(result.stream().anyMatch(item -> "JIANDAOYUN".equals(item.get("type"))));
        assertTrue(result.stream().anyMatch(item -> "DINGTALK".equals(item.get("type"))));
    }

    @Test
    void manualSyncReturnsAcceptedPersistentTask() {
        ExternalConnector jdy = connector("JIANDAOYUN", Set.of("PULL_RESUME"));
        ConnectorRegistry registry = new ConnectorRegistry(List.of(jdy));
        IntegrationTaskService tasks = mock(IntegrationTaskService.class);
        IntegrationSyncTask task = new IntegrationSyncTask();
        task.setId(88L);
        task.setStatus("QUEUED");
        when(tasks.create("JIANDAOYUN", "PULL_RESUME", "MANUAL")).thenReturn(task);
        ConnectorController controller = new ConnectorController(registry, tasks);

        ResponseEntity<Map<String, Object>> response = controller.sync("jiandaoyun", Map.of("taskType", "PULL_RESUME"));

        assertEquals(202, response.getStatusCode().value());
        assertEquals(88L, response.getBody().get("taskId"));
        assertEquals("QUEUED", response.getBody().get("status"));
    }

    private ExternalConnector connector(String type, Set<String> capabilities) {
        return new ExternalConnector() {
            @Override public String type() { return type; }
            @Override public Set<String> capabilities() { return capabilities; }
            @Override public ConnectionTestResult test() {
                return ConnectionTestResult.success("ok", Map.of());
            }
            @Override public Map<String, Object> status() { return Map.of("configured", true); }
        };
    }
}
