package com.hr.screener.integration.connector.dingtalk;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.annotation.SaMode;
import com.hr.screener.integration.model.IntegrationSyncTask;
import com.hr.screener.integration.service.IntegrationTaskService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 钉钉组织同步触发 API。
 *
 * <p>所有触发同步的接口需要 TENANT_ADMIN 以上角色，并创建 IntegrationSyncTask 由
 * DingTalkSyncWorker 异步执行。前端可凭 taskId 轮询任务状态。
 */
@RestController
@RequestMapping("/api/hr/sync/dingtalk")
public class DingTalkSyncController {

    private final IntegrationTaskService tasks;
    private final DingTalkOrgSyncService syncService;
    private final DingTalkConfig config;

    public DingTalkSyncController(IntegrationTaskService tasks,
                                  DingTalkOrgSyncService syncService,
                                  DingTalkConfig config) {
        this.tasks = tasks;
        this.syncService = syncService;
        this.config = config;
    }

    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/org")
    public ResponseEntity<Map<String, Object>> triggerOrgSync() {
        return ResponseEntity.accepted().body(createTask(DingTalkConnector.TASK_ORG_SYNC));
    }

    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/employees")
    public ResponseEntity<Map<String, Object>> triggerEmployeeSync() {
        return ResponseEntity.accepted().body(createTask(DingTalkConnector.TASK_EMPLOYEE_SYNC));
    }

    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/resignations")
    public ResponseEntity<Map<String, Object>> triggerResignationCheck() {
        return ResponseEntity.accepted().body(createTask(DingTalkConnector.TASK_RESIGNATION_CHECK));
    }

    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/status")
    public Map<String, Object> status() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("configured", config.isConfigured());
        m.put("orgSyncEnabled", config.orgSyncEnabled());
        m.put("notificationEnabled", config.notificationEnabled());
        m.put("capabilities", new DingTalkConnector(config, null).capabilities());
        return m;
    }

    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/reconcile")
    public ResponseEntity<Map<String, Object>> triggerReconcile() {
        // 对账也通过任务系统走，便于审计和重试
        return ResponseEntity.accepted().body(createTask("RECONCILE"));
    }

    private Map<String, Object> createTask(String taskType) {
        // 对账任务由 SyncService.reconcile 处理，但 Worker 路由不含 RECONCILE，
        // 这里同步执行便于前端立即拿到结果。仍创建任务记录便于审计。
        if ("RECONCILE".equals(taskType)) {
            IntegrationSyncTask task = tasks.create("DINGTALK", taskType, "MANUAL");
            try {
                DingTalkOrgSyncService.ReconcileResult r = syncService.reconcile(task.getId());
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("taskId", task.getId());
                m.put("aligned", r.aligned());
                m.put("remoteDeptCount", r.remoteDeptCount());
                m.put("localDeptCount", r.localDeptCount());
                m.put("remoteEmployeeCount", r.remoteEmployeeCount());
                m.put("localEmployeeCount", r.localEmployeeCount());
                m.put("deptDiff", r.deptDiff());
                m.put("employeeDiff", r.employeeDiff());
                return m;
            } catch (Exception e) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("taskId", task.getId());
                m.put("error", e.getMessage());
                return m;
            }
        }
        IntegrationSyncTask task = tasks.create("DINGTALK", taskType, "MANUAL");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("taskId", task.getId());
        m.put("status", task.getStatus());
        m.put("traceId", task.getTraceId());
        return m;
    }
}
