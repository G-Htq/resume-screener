package com.hr.screener.mail;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 邮件导入定时轮询调度器。
 *
 * 仅当 app.mail-poll-enabled=true 时装配（默认 false，即默认仅手动按钮可用）。
 * 间隔由 app.mail-poll-interval（毫秒，默认 600000=10分钟）控制。
 * 每次触发遍历所有 ACTIVE 且 mail.import.enabled=true 的租户邮箱。
 */
@Slf4j
@Configuration
@ConditionalOnProperty(name = "app.mail-poll-enabled", havingValue = "true")
public class MailPollScheduler {

    private final EmailImportService emailImportService;

    public MailPollScheduler(EmailImportService emailImportService) {
        this.emailImportService = emailImportService;
    }

    @Scheduled(fixedDelayString = "${app.mail-poll-interval:600000}")
    public void pollAllTenants() {
        try {
            int total = emailImportService.pollAllTenants(null);
            if (total > 0) {
                log.info("邮件定时轮询完成: 合计导入 {} 份简历", total);
            }
        } catch (Exception e) {
            log.error("邮件定时轮询异常", e);
        }
    }
}
