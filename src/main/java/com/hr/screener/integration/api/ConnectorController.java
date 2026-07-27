package com.hr.screener.integration.api;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.annotation.SaMode;
import com.hr.screener.integration.connector.ConnectionTestResult;
import com.hr.screener.integration.connector.ConnectorRegistry;
import com.hr.screener.integration.connector.ExternalConnector;
import com.hr.screener.integration.model.IntegrationSyncTask;
import com.hr.screener.integration.service.IntegrationTaskService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/connectors")
public class ConnectorController {

    private final ConnectorRegistry registry;
    private final IntegrationTaskService tasks;

    public ConnectorController(ConnectorRegistry registry, IntegrationTaskService tasks) {
        this.registry = registry;
        this.tasks = tasks;
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping
    public List<Map<String, Object>> list() {
        return registry.list().stream().map(this::summary).toList();
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/{type}/status")
    public Map<String, Object> status(@PathVariable String type) {
        ExternalConnector connector = registry.require(type);
        Map<String, Object> result = new LinkedHashMap<>(connector.status());
        result.put("type", connector.type());
        result.put("capabilities", connector.capabilities());
        return result;
    }

    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/{type}/test")
    public ResponseEntity<ConnectionTestResult> test(@PathVariable String type) {
        ConnectionTestResult result = registry.require(type).test();
        return result.success() ? ResponseEntity.ok(result) : ResponseEntity.badRequest().body(result);
    }

    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/{type}/sync")
    public ResponseEntity<Map<String, Object>> sync(@PathVariable String type,
                                                     @RequestBody(required = false) Map<String, Object> body) {
        ExternalConnector connector = registry.require(type);
        String taskType = body == null ? "PULL_RESUME"
                : String.valueOf(body.getOrDefault("taskType", "PULL_RESUME")).toUpperCase();
        if (!connector.capabilities().contains(taskType)) {
            throw new IllegalArgumentException("连接器不支持任务: " + taskType);
        }
        IntegrationSyncTask task = tasks.create(connector.type(), taskType, "MANUAL");
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("taskId", task.getId());
        response.put("status", task.getStatus());
        response.put("traceId", task.getTraceId());
        return ResponseEntity.accepted().body(response);
    }

    private Map<String, Object> summary(ExternalConnector connector) {
        Map<String, Object> result = new LinkedHashMap<>(connector.status());
        result.put("type", connector.type());
        result.put("capabilities", connector.capabilities());
        return result;
    }
}
