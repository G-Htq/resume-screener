package com.hr.screener.entity;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 邮件导入记录 - 用于幂等控制与导入历史展示
 *
 * 唯一约束 (tenant_id, message_uid, attachment_name)：
 * 同一封邮件（IMAP UID）的同一个附件只会被导入一次，防止定时轮询重复入库。
 *
 * 集成说明：EmailImportService 在落盘附件、创建 Resume 记录后写入本表；
 * 无附件邮件也会写一条 SKIPPED_NO_ATTACHMENT 记录，避免每次轮询重复解析。
 */
@Entity
@Table(name = "email_import_log",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_email_import_uid_att",
                columnNames = {"tenant_id", "message_uid", "attachment_name"}))
public class EmailImportLog extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** IMAP 邮件 UID（Folder 内稳定唯一） */
    @Column(name = "message_uid", nullable = false)
    private long messageUid;

    /** 邮件主题 */
    @Column(length = 500)
    private String messageSubject;

    /** 发件人地址 */
    @Column(length = 200)
    private String sender;

    /** 附件原始文件名（无附件时填 __none__） */
    @Column(name = "attachment_name", nullable = false, length = 300)
    private String attachmentName;

    /** 邮件发送时间 */
    private LocalDateTime messageDate;

    /** 关联的简历 ID（IMPORTED 时非空） */
    private Long resumeId;

    /** 导入状态：IMPORTED / SKIPPED_NO_ATTACHMENT / FAILED */
    @Column(length = 30)
    private String importStatus;

    /** 失败原因（FAILED 时填写） */
    @Column(length = 500)
    private String failReason;

    /** LLM provider selected when the durable parse job was queued. */
    @Column(length = 50)
    private String provider;

    /** Whether screening should run after this resume is parsed successfully. */
    @Column(nullable = false)
    private boolean autoScreen;

    /** Number of parse attempts already started. */
    @Column(nullable = false)
    private int parseAttempts;

    /** Earliest time at which a queued/recovery attempt may start. */
    private LocalDateTime nextAttemptAt;

    private LocalDateTime parseStartedAt;

    private LocalDateTime parseCompletedAt;

    /** 落盘的附件路径（MANUAL_REVIEW/SKIPPED_NON_RESUME 时保留文件，供人工强制重新处理） */
    @Column(length = 500)
    private String filePath;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public long getMessageUid() { return messageUid; }
    public void setMessageUid(long messageUid) { this.messageUid = messageUid; }
    public String getMessageSubject() { return messageSubject; }
    public void setMessageSubject(String messageSubject) { this.messageSubject = messageSubject; }
    public String getSender() { return sender; }
    public void setSender(String sender) { this.sender = sender; }
    public String getAttachmentName() { return attachmentName; }
    public void setAttachmentName(String attachmentName) { this.attachmentName = attachmentName; }
    public LocalDateTime getMessageDate() { return messageDate; }
    public void setMessageDate(LocalDateTime messageDate) { this.messageDate = messageDate; }
    public Long getResumeId() { return resumeId; }
    public void setResumeId(Long resumeId) { this.resumeId = resumeId; }
    public String getImportStatus() { return importStatus; }
    public void setImportStatus(String importStatus) { this.importStatus = importStatus; }
    public String getFailReason() { return failReason; }
    public void setFailReason(String failReason) { this.failReason = failReason; }
    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public boolean isAutoScreen() { return autoScreen; }
    public void setAutoScreen(boolean autoScreen) { this.autoScreen = autoScreen; }
    public int getParseAttempts() { return parseAttempts; }
    public void setParseAttempts(int parseAttempts) { this.parseAttempts = parseAttempts; }
    public LocalDateTime getNextAttemptAt() { return nextAttemptAt; }
    public void setNextAttemptAt(LocalDateTime nextAttemptAt) { this.nextAttemptAt = nextAttemptAt; }
    public LocalDateTime getParseStartedAt() { return parseStartedAt; }
    public void setParseStartedAt(LocalDateTime parseStartedAt) { this.parseStartedAt = parseStartedAt; }
    public LocalDateTime getParseCompletedAt() { return parseCompletedAt; }
    public void setParseCompletedAt(LocalDateTime parseCompletedAt) { this.parseCompletedAt = parseCompletedAt; }
    public String getFilePath() { return filePath; }
    public void setFilePath(String filePath) { this.filePath = filePath; }
}
