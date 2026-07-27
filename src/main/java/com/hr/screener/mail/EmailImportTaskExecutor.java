package com.hr.screener.mail;

import com.hr.screener.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

/** Runs IMAP collection outside the HTTP request and prevents tenant overlap. */
@Slf4j
@Component
public class EmailImportTaskExecutor {

    private final EmailImportService service;
    private final Executor executor;
    private final Set<Long> runningTenants = ConcurrentHashMap.newKeySet();
    /** 每个租户最近一次导入的 ImportSummary 快照，供前端轮询消费 */
    private final Map<Long, Map<String, Object>> lastResults = new ConcurrentHashMap<>();

    public EmailImportTaskExecutor(EmailImportService service,
                                   @Qualifier("taskExecutor") Executor executor) {
        this.service = service;
        this.executor = executor;
    }

    public boolean submit(Long tenantId, String provider) {
        if (tenantId == null || !runningTenants.add(tenantId)) return false;
        try {
            executor.execute(() -> run(tenantId, provider));
            return true;
        } catch (RuntimeException e) {
            runningTenants.remove(tenantId);
            log.error("提交邮件收取任务失败: tenantId={}", tenantId, e);
            return false;
        }
    }

    void run(Long tenantId, String provider) {
        TenantContext.setTenantId(tenantId);
        try {
            EmailImportService.ImportSummary summary = service.importNow(provider);
            log.info("后台邮件收取完成: tenantId={}, success={}, imported={}, skipped={}, failed={}",
                    tenantId, summary.success, summary.imported, summary.skipped, summary.failed);
            // 持久化结果供前端轮询
            Map<String, Object> result = new java.util.LinkedHashMap<>();
            result.put("success", summary.success);
            result.put("message", summary.message);
            result.put("imported", summary.imported);
            result.put("skipped", summary.skipped);
            result.put("failed", summary.failed);
            result.put("importedResumeIds", summary.importedResumeIds);
            lastResults.put(tenantId, result);
        } catch (Exception e) {
            log.error("后台邮件收取异常: tenantId={}", tenantId, e);
            lastResults.put(tenantId, Map.of("success", false, "message", "后台收取异常: " + e.getMessage()));
        } finally {
            TenantContext.clear();
            runningTenants.remove(tenantId);
        }
    }

    public boolean isRunning(Long tenantId) {
        return tenantId != null && runningTenants.contains(tenantId);
    }

    /** 获取最近一次导入结果，消费后清除（避免一直显示上一次的结果） */
    public Map<String, Object> pollLastResult(Long tenantId) {
        return tenantId != null ? lastResults.remove(tenantId) : null;
    }

    /** 汇总当前租户待处理队列深度 */
    public Map<String, Object> parseQueueSummary(Long tenantId) {
        if (tenantId == null) return Map.of();
        long queued = service.countImportStatus(tenantId, "QUEUED");
        long processing = service.countImportStatus(tenantId, "PROCESSING");
        long checking = service.countImportStatus(tenantId, "CHECKING");
        return Map.of("queued", queued, "processing", processing, "checking", checking);
    }
}
