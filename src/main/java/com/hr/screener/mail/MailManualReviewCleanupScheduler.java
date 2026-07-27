package com.hr.screener.mail;

import com.hr.screener.entity.EmailImportLog;
import com.hr.screener.entity.SysTenant;
import com.hr.screener.repository.EmailImportLogRepository;
import com.hr.screener.repository.SysTenantRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDateTime;

/**
 * 人工复核附件的保留期清理器。
 * 默认保留30天，过期后删除文件并保留审计日志（状态 FAILED + 原因说明）。
 */
@Slf4j
@Component
public class MailManualReviewCleanupScheduler {

    private final EmailImportLogRepository logs;
    private final SysTenantRepository tenants;
    private final int retentionDays;

    public MailManualReviewCleanupScheduler(EmailImportLogRepository logs,
                                            SysTenantRepository tenants,
                                            @Value("${app.mail-manual-review-retention-days:30}") int retentionDays) {
        this.logs = logs;
        this.tenants = tenants;
        this.retentionDays = Math.max(1, retentionDays);
    }

    @Scheduled(fixedDelayString = "${app.mail-manual-review-cleanup-interval:21600000}")
    public void cleanup() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(retentionDays);
        for (SysTenant tenant : tenants.findByStatus("ACTIVE")) {
            for (EmailImportLog job : logs.findTop50ByTenantIdAndImportStatusAndCreatedAtBeforeOrderByCreatedAtAsc(
                    tenant.getId(), "MANUAL_REVIEW", cutoff)) {
                boolean deleted = false;
                if (job.getFilePath() != null) {
                    try {
                        deleted = Files.deleteIfExists(Paths.get(job.getFilePath()));
                    } catch (Exception e) {
                        log.warn("清理人工复核文件失败，保留下次重试: jobId={}, file={}", job.getId(), job.getFilePath(), e);
                        continue;
                    }
                }
                job.setImportStatus("FAILED");
                job.setFailReason("人工复核超过" + retentionDays + "天，文件已自动清理" + (deleted ? "" : "（文件已不存在）"));
                job.setParseCompletedAt(LocalDateTime.now());
                logs.save(job);
                log.info("到期人工复核已清理: tenantId={}, jobId={}, file={}", tenant.getId(), job.getId(), job.getAttachmentName());
            }
        }
    }
}
