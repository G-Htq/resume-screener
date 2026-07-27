package com.hr.screener.integration.api;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.annotation.SaMode;
import com.hr.screener.integration.model.IntegrationSyncTask;
import com.hr.screener.integration.service.IntegrationTaskService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/integration/sync-tasks")
public class IntegrationTaskController {
    private final IntegrationTaskService tasks;

    public IntegrationTaskController(IntegrationTaskService tasks) {
        this.tasks = tasks;
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping
    public List<IntegrationSyncTask> list() {
        return tasks.listCurrentTenant();
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/{id}")
    public IntegrationSyncTask get(@PathVariable Long id) {
        return tasks.getTenantTask(id);
    }

    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/{id}/retry")
    public ResponseEntity<Map<String, Object>> retry(@PathVariable Long id,
                                                      @RequestBody(required = false) Map<String, String> body) {
        String reason = body == null ? "人工重试" : body.getOrDefault("reason", "人工重试");
        IntegrationSyncTask task = tasks.retry(id, reason);
        return ResponseEntity.accepted().body(Map.of("taskId", task.getId(), "status", task.getStatus()));
    }
}
