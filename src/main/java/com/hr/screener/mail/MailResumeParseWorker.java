package com.hr.screener.mail;

import com.hr.screener.entity.EmailImportLog;
import com.hr.screener.entity.Resume;
import com.hr.screener.repository.EmailImportLogRepository;
import com.hr.screener.repository.ResumeRepository;
import com.hr.screener.service.ScreeningService;
import com.hr.screener.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Single durable consumer for mail-imported resumes. Queue state lives in
 * email_import_log, so a container restart resumes PROCESSING jobs instead of
 * losing an in-memory executor task.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.mail-parse-worker-enabled", havingValue = "true", matchIfMissing = true)
public class MailResumeParseWorker {

    private static final List<String> READY_STATUSES = List.of("PROCESSING", "QUEUED");

    private final EmailImportLogRepository jobs;
    private final ResumeRepository resumes;
    private final ScreeningService screeningService;
    private final int maxAttempts;

    public MailResumeParseWorker(EmailImportLogRepository jobs,
                                 ResumeRepository resumes,
                                 ScreeningService screeningService,
                                 @Value("${app.mail-parse-max-attempts:3}") int maxAttempts) {
        this.jobs = jobs;
        this.resumes = resumes;
        this.screeningService = screeningService;
        this.maxAttempts = Math.max(1, maxAttempts);
    }

    @Scheduled(fixedDelayString = "${app.mail-parse-worker-interval:1000}")
    public void poll() {
        recoverStaleChecking();
        processNext();
    }

    /**
     * 崩溃恢复：CHECKING 超过5分钟视为前一进程中断。
     * 有 Resume+文件 -> 重新排队；仅有文件 -> MANUAL_REVIEW；无文件 -> FAILED。
     */
    private void recoverStaleChecking() {
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(5);
        for (EmailImportLog job : jobs.findTop50ByImportStatusAndCreatedAtBeforeOrderByCreatedAtAsc("CHECKING", cutoff)) {
            boolean fileExists = job.getFilePath() != null && java.nio.file.Files.exists(java.nio.file.Paths.get(job.getFilePath()));
            Resume resume = job.getResumeId() != null
                    ? resumes.findByIdAndTenantId(job.getResumeId(), job.getTenantId()).orElse(null)
                    : null;
            if (resume != null && fileExists) {
                resume.setStatus("QUEUED");
                resumes.save(resume);
                job.setImportStatus("QUEUED");
                job.setNextAttemptAt(LocalDateTime.now());
                job.setFailReason("检测到上次处理中断，已自动恢复队列");
            } else if (fileExists) {
                job.setImportStatus("MANUAL_REVIEW");
                job.setFailReason("检测到上次处理中断，文件已保留，请人工重新处理");
            } else {
                job.setImportStatus("FAILED");
                job.setFailReason("检测到上次处理中断，且未找到保留文件");
                job.setParseCompletedAt(LocalDateTime.now());
            }
            jobs.save(job);
            log.warn("恢复过期 CHECKING 任务: jobId={}, newStatus={}", job.getId(), job.getImportStatus());
        }
    }

    /** Process at most one job. The scheduler is deliberately single-consumer. */
    public boolean processNext() {
        EmailImportLog job = jobs.findNextReady(READY_STATUSES, LocalDateTime.now()).orElse(null);
        if (job == null) return false;

        // 崩溃恢复安全：如果已经达到最大重试次数，直接终结，不再递增
        if (job.getParseAttempts() >= maxAttempts) {
            String msg = "已达最大重试次数(" + maxAttempts + ")，拒绝再次处理";
            job.setImportStatus("FAILED");
            job.setFailReason(msg);
            job.setParseCompletedAt(LocalDateTime.now());
            jobs.save(job);
            log.warn("邮件导入任务因已达最大重试次数而终结: jobId={}, attempts={}", job.getId(), job.getParseAttempts());
            // 同时标记关联的 Resume 为 FAILED
            resumes.findByIdAndTenantId(job.getResumeId(), job.getTenantId()).ifPresent(r -> {
                r.setStatus("FAILED");
                resumes.save(r);
            });
            return true;
        }

        job.setImportStatus("PROCESSING");
        job.setParseAttempts(job.getParseAttempts() + 1);
        job.setParseStartedAt(LocalDateTime.now());
        job.setFailReason(null);
        jobs.saveAndFlush(job);

        Resume resume = resumes.findByIdAndTenantId(job.getResumeId(), job.getTenantId()).orElse(null);
        if (resume == null) {
            failOrRetry(job, null, "排队任务关联的简历不存在");
            return true;
        }

        resume.setStatus("PARSING");
        resumes.save(resume);
        TenantContext.setTenantId(job.getTenantId());
        try {
            screeningService.doParse(resume.getId(), resume.getFilePath(), resume.getFileName(), job.getProvider());
            Resume parsed = resumes.findByIdAndTenantId(resume.getId(), job.getTenantId()).orElse(resume);
            if (!"PARSED".equals(parsed.getStatus())) {
                failOrRetry(job, parsed, "简历解析未成功，状态=" + parsed.getStatus());
                return true;
            }

            job.setImportStatus("COMPLETED");
            job.setParseCompletedAt(LocalDateTime.now());
            job.setNextAttemptAt(null);
            jobs.save(job);

            if (job.isAutoScreen() && !"DUPLICATE".equals(parsed.getDedupStatus())) {
                try {
                    screeningService.screenResumeAgainstAllJobs(parsed.getId(), job.getProvider());
                } catch (Exception e) {
                    job.setFailReason("解析成功，但自动筛选失败: " + truncate(e.getMessage(), 400));
                    jobs.save(job);
                    log.warn("邮件简历自动筛选失败: resumeId={}", parsed.getId(), e);
                }
            }
            log.info("邮件简历顺序解析完成: jobId={}, resumeId={}, attempts={}",
                    job.getId(), parsed.getId(), job.getParseAttempts());
        } catch (Exception e) {
            failOrRetry(job, resume, e.getMessage());
            log.error("邮件简历顺序解析异常: jobId={}, resumeId={}", job.getId(), resume.getId(), e);
        } finally {
            TenantContext.clear();
        }
        return true;
    }

    private void failOrRetry(EmailImportLog job, Resume resume, String reason) {
        job.setFailReason(truncate(reason, 500));
        if (job.getParseAttempts() < maxAttempts) {
            job.setImportStatus("QUEUED");
            job.setNextAttemptAt(LocalDateTime.now().plusSeconds(30L * job.getParseAttempts()));
            if (resume != null) {
                resume.setStatus("QUEUED");
                resumes.save(resume);
            }
        } else {
            job.setImportStatus("FAILED");
            job.setParseCompletedAt(LocalDateTime.now());
            if (resume != null) {
                resume.setStatus("FAILED");
                resumes.save(resume);
            }
        }
        jobs.save(job);
    }

    private String truncate(String value, int max) {
        if (value == null || value.isBlank()) return "未知解析错误";
        return value.length() <= max ? value : value.substring(0, max);
    }
}
