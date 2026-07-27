package com.hr.screener.integration.connector.dingtalk;

import com.hr.screener.integration.model.IntegrationSyncTask;
import com.hr.screener.integration.service.IntegrationTaskService;
import com.hr.screener.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 钉钉同步任务 Worker。
 *
 * <p>每 30 秒扫描一次 IntegrationSyncTask，领取状态为 QUEUED 或 RETRY_WAIT 的
 * DINGTALK ORG_SYNC / EMPLOYEE_SYNC / RESIGNATION_CHECK 任务并执行。
 *
 * <p>跨租户：claim 不依赖租户上下文，执行前根据 task.tenantId 设置 TenantContext，
 * 执行后清除，避免线程复用导致租户串号。
 */
@Component
public class DingTalkSyncWorker {

    private static final Logger log = LoggerFactory.getLogger(DingTalkSyncWorker.class);
    private static final List<TaskRoute> ROUTES = List.of(
            new TaskRoute(DingTalkConnector.TASK_ORG_SYNC),
            new TaskRoute(DingTalkConnector.TASK_EMPLOYEE_SYNC),
            new TaskRoute(DingTalkConnector.TASK_RESIGNATION_CHECK));

    private final IntegrationTaskService tasks;
    private final DingTalkOrgSyncService syncService;
    private final DingTalkConfig config;

    public DingTalkSyncWorker(IntegrationTaskService tasks,
                               DingTalkOrgSyncService syncService,
                               DingTalkConfig config) {
        this.tasks = tasks;
        this.syncService = syncService;
        this.config = config;
    }

    @Scheduled(fixedDelayString = "${app.dingtalk-sync-interval:30000}")
    public void tick() {
        for (TaskRoute route : ROUTES) {
            try {
                processRoute(route);
            } catch (Exception e) {
                log.error("钉钉同步 Worker 异常：taskType={}", route.taskType(), e);
            }
        }
    }

    private void processRoute(TaskRoute route) {
        for (int i = 0; i < MAX_PER_TICK; i++) {
            Optional<IntegrationSyncTask> opt = tasks.claimNextReady(
                    "DINGTALK", route.taskType(), LocalDateTime.now());
            if (opt.isEmpty()) break;
            IntegrationSyncTask task = opt.get();
            executeTask(task);
        }
    }

    private void executeTask(IntegrationSyncTask task) {
        TenantContext.setTenantId(task.getTenantId());
        try {
            // 全量同步类任务必须 org-sync.enabled=true；离职检查可以独立启用
            if (isOrgSyncTask(task) && !config.orgSyncEnabled()) {
                tasks.markDeadLetter(task.getId(), "ORG_SYNC_DISABLED",
                        "租户未启用 dingtalk.org-sync.enabled");
                return;
            }
            switch (task.getTaskType()) {
                case DingTalkConnector.TASK_ORG_SYNC -> syncService.syncDepartments(task.getId());
                case DingTalkConnector.TASK_EMPLOYEE_SYNC -> syncService.syncEmployees(task.getId());
                case DingTalkConnector.TASK_RESIGNATION_CHECK -> syncService.syncResignations(task.getId());
                default -> tasks.markDeadLetter(task.getId(), "UNKNOWN_TASK_TYPE",
                        "未知的钉钉任务类型: " + task.getTaskType());
            }
        } catch (Exception e) {
            log.error("钉钉任务执行异常：taskId={}, taskType={}", task.getId(), task.getTaskType(), e);
            try {
                tasks.markExecutionFailed(task.getId(), "EXECUTION_ERROR",
                        e.getMessage(), LocalDateTime.now().plusMinutes(5));
            } catch (Exception ex) {
                log.warn("标记任务失败状态时异常：taskId={}", task.getId(), ex);
            }
        } finally {
            TenantContext.clear();
        }
    }

    private boolean isOrgSyncTask(IntegrationSyncTask task) {
        return DingTalkConnector.TASK_ORG_SYNC.equals(task.getTaskType())
                || DingTalkConnector.TASK_EMPLOYEE_SYNC.equals(task.getTaskType());
    }

    /** 单 tick 内每个 taskType 最多处理 3 个任务，避免长尾阻塞其他类型 */
    private static final int MAX_PER_TICK = 3;

    private record TaskRoute(String taskType) { }
}
