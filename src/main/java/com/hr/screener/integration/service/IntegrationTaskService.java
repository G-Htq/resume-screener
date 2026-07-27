package com.hr.screener.integration.service;

import com.hr.screener.integration.model.IntegrationSyncTask;
import com.hr.screener.integration.repository.IntegrationSyncTaskRepository;
import com.hr.screener.tenant.TenantContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class IntegrationTaskService {

    private static final List<String> ACTIVE_STATUSES = List.of("QUEUED", "RUNNING", "RETRY_WAIT");

    private final IntegrationSyncTaskRepository tasks;

    public IntegrationTaskService(IntegrationSyncTaskRepository tasks) {
        this.tasks = tasks;
    }

    @Transactional
    public IntegrationSyncTask create(String connectorType, String taskType, String triggerType) {
        Long tenantId = requireTenant();
        String connector = normalize(connectorType);
        String task = normalize(taskType);
        String trigger = normalize(triggerType);
        Optional<IntegrationSyncTask> active =
                tasks.findFirstByTenantIdAndConnectorTypeAndTaskTypeAndStatusInOrderByCreatedAtDesc(
                        tenantId, connector, task, ACTIVE_STATUSES);
        if (active.isPresent()
                && !("MANUAL".equals(trigger)
                     && "SCHEDULED".equals(active.get().getTriggerType()))) {
            return active.get();
        }

        IntegrationSyncTask created = new IntegrationSyncTask();
        created.setConnectorType(connector);
        created.setTaskType(task);
        created.setTriggerType(trigger);
        created.setStatus("QUEUED");
        created.setProgress(0);
        created.setTraceId(UUID.randomUUID().toString());
        return tasks.save(created);
    }

    @Transactional
    public Optional<IntegrationSyncTask> claimNextReady(
            String connectorType, String taskType, LocalDateTime readyAt) {
        if (readyAt == null) throw new IllegalArgumentException("领取时间不能为空");
        List<IntegrationSyncTask> ready = tasks.findReadyForDispatch(
                normalize(connectorType), normalize(taskType), readyAt, PageRequest.of(0, 1));
        if (ready.isEmpty()) return Optional.empty();

        IntegrationSyncTask task = ready.get(0);
        task.setStatus("RUNNING");
        task.setAttemptCount(task.getAttemptCount() + 1);
        task.setStartedAt(LocalDateTime.now());
        task.setFinishedAt(null);
        task.setNextRetryAt(null);
        task.setErrorCode(null);
        task.setErrorMessage(null);
        return Optional.of(tasks.save(task));
    }

    @Transactional
    public IntegrationSyncTask markSucceeded(Long taskId) {
        IntegrationSyncTask task = getTenantTask(taskId);
        requireRunning(task);
        task.setStatus("SUCCEEDED");
        task.setProgress(100);
        task.setErrorCode(null);
        task.setErrorMessage(null);
        task.setNextRetryAt(null);
        task.setFinishedAt(LocalDateTime.now());
        return tasks.save(task);
    }

    @Transactional
    public IntegrationSyncTask markRetryWait(
            Long taskId, String errorCode, String errorMessage, LocalDateTime nextRetryAt) {
        if (nextRetryAt == null) throw new IllegalArgumentException("下次重试时间不能为空");
        IntegrationSyncTask task = getTenantTask(taskId);
        requireRunning(task);
        task.setStatus("RETRY_WAIT");
        task.setErrorCode(errorCode);
        task.setErrorMessage(errorMessage);
        task.setNextRetryAt(nextRetryAt);
        task.setFinishedAt(null);
        return tasks.save(task);
    }

    @Transactional
    public IntegrationSyncTask markExecutionFailed(
            Long taskId, String errorCode, String errorMessage, LocalDateTime nextRetryAt) {
        if (nextRetryAt == null) throw new IllegalArgumentException("下次重试时间不能为空");
        IntegrationSyncTask task = getTenantTask(taskId);
        requireRunning(task);
        task.setErrorCode(errorCode);
        task.setErrorMessage(errorMessage);
        if (task.getAttemptCount() >= task.getMaxAttempts()) {
            task.setStatus("DEAD_LETTER");
            task.setNextRetryAt(null);
            task.setFinishedAt(LocalDateTime.now());
        } else {
            task.setStatus("RETRY_WAIT");
            task.setNextRetryAt(nextRetryAt);
            task.setFinishedAt(null);
        }
        return tasks.save(task);
    }

    @Transactional
    public IntegrationSyncTask markDeadLetter(Long taskId, String errorCode, String errorMessage) {
        IntegrationSyncTask task = getTenantTask(taskId);
        task.setStatus("DEAD_LETTER");
        task.setErrorCode(errorCode);
        task.setErrorMessage(errorMessage);
        task.setNextRetryAt(null);
        task.setFinishedAt(LocalDateTime.now());
        return tasks.save(task);
    }

    @Transactional
    public IntegrationSyncTask retry(Long taskId, String reason) {
        IntegrationSyncTask original = getTenantTask(taskId);
        if (!List.of("DEAD_LETTER", "FAILED", "CANCELLED").contains(original.getStatus())) {
            throw new IllegalStateException("只有失败、死信或已取消任务可以重试");
        }
        IntegrationSyncTask retry = new IntegrationSyncTask();
        retry.setConnectorType(original.getConnectorType());
        retry.setTaskType(original.getTaskType());
        retry.setTriggerType("RETRY");
        retry.setStatus("QUEUED");
        retry.setProgress(0);
        retry.setRetryOfTaskId(original.getId());
        retry.setRetryReason(reason);
        retry.setTraceId(UUID.randomUUID().toString());
        return tasks.save(retry);
    }

    @Transactional(readOnly = true)
    public List<IntegrationSyncTask> listCurrentTenant() {
        return tasks.findByTenantIdOrderByCreatedAtDesc(requireTenant());
    }

    @Transactional(readOnly = true)
    public IntegrationSyncTask getTenantTask(Long taskId) {
        return tasks.findByIdAndTenantId(taskId, requireTenant())
                .orElseThrow(() -> new IllegalArgumentException("同步任务不存在"));
    }

    private void requireRunning(IntegrationSyncTask task) {
        if (!"RUNNING".equals(task.getStatus())) {
            throw new IllegalStateException("只有运行中的任务可以完成或等待重试");
        }
    }

    private Long requireTenant() {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) throw new IllegalStateException("缺少租户上下文");
        return tenantId;
    }

    private String normalize(String value) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("任务参数不能为空");
        return value.trim().toUpperCase();
    }
}
