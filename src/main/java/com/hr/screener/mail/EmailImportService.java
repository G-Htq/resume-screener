package com.hr.screener.mail;

import com.hr.screener.config.ConfigService;
import com.hr.screener.entity.EmailImportLog;
import com.hr.screener.entity.LifecycleStatus;
import com.hr.screener.entity.Resume;
import com.hr.screener.entity.SysTenant;
import com.hr.screener.repository.EmailImportLogRepository;
import com.hr.screener.repository.ResumeRepository;
import com.hr.screener.repository.SysTenantRepository;
import com.hr.screener.service.ResumeParserService;
import com.hr.screener.service.ScreeningService;
import com.hr.screener.tenant.TenantContext;
import jakarta.mail.*;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeUtility;
import jakarta.mail.search.FlagTerm;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

/**
 * 邮件简历导入服务（IMAP SSL + 授权码）。
 *
 * 流程：连接租户邮箱 -> 取未读邮件 -> 解析附件 -> 校验(类型/大小) ->
 * 幂等检查(email_import_log) -> 落盘 -> 建 Resume(PARSING) -> 提交异步解析(+可选自动筛选)。
 *
 * 幂等：email_import_log 唯一约束 (tenant_id, message_uid, attachment_name)，
 * 同一封邮件的同一附件只导入一次；处理成功后给邮件打 SEEN 标记，下一轮不再拉取。
 *
 * 去重与筛选：复用 ScreeningService.doParse 内的 DeduplicationService；
 * 若 mail.import.auto-screen=true，提交 parseAndAutoScreenAsync，解析后对非 DUPLICATE 简历
 * 自动跑「×所有启用岗位」筛选。
 *
 * 租户上下文：定时轮询与手动触发都在方法内显式 setTenantId/clear，不依赖 HTTP 过滤器。
 */
@Slf4j
@Service
public class EmailImportService {

    /** 无附件邮件在幂等表中的占位附件名 */
    private static final String NO_ATTACHMENT = "__none__";

    private final ConfigService configService;
    private final ResumeRepository resumeRepository;
    private final EmailImportLogRepository importLogRepository;
    private final SysTenantRepository sysTenantRepository;
    private final ResumeParserService resumeParserService;
    private final ResumeAttachmentClassifier attachmentClassifier;

    @Value("${upload.dir:./uploads}")
    private String uploadDir;

    @Value("${app.mail-max-per-poll:200}")
    private int maxPerPoll;

    public EmailImportService(ConfigService configService,
                              ResumeRepository resumeRepository,
                              EmailImportLogRepository importLogRepository,
                              SysTenantRepository sysTenantRepository,
                              ResumeParserService resumeParserService,
                              ResumeAttachmentClassifier attachmentClassifier) {
        this.configService = configService;
        this.resumeRepository = resumeRepository;
        this.importLogRepository = importLogRepository;
        this.sysTenantRepository = sysTenantRepository;
        this.resumeParserService = resumeParserService;
        this.attachmentClassifier = attachmentClassifier;
    }

    // ==================== 配置读取 ====================

    /** 读取当前 TenantContext 租户的邮件配置（调用方需先 setTenantId） */
    private MailConfig loadMailConfig() {
        return new MailConfig(
                configService.getString("mail.imap.host", ""),
                configService.getInt("mail.imap.port", 993),
                configService.getString("mail.imap.username", ""),
                configService.getString("mail.imap.password", ""),
                configService.getString("mail.imap.folder", "INBOX"),
                configService.getString("mail.import.subject-filter", ""),
                configService.getBoolean("mail.import.auto-screen", false),
                configService.getBoolean("mail.imap.ssl-strict", false)
        );
    }

    // ==================== 手动触发（当前租户） ====================

    /**
     * 手动"立即拉取"：当前租户，不受 mail.import.enabled 开关限制（开关仅控制定时轮询）。
     * TenantContext 由 TenantFilter 在 HTTP 线程注入，此处不接管其生命周期。
     */
    public ImportSummary importNow(String provider) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) {
            return ImportSummary.failed("无法获取租户信息，请重新登录");
        }
        MailConfig cfg = loadMailConfig();
        if (!cfg.isComplete()) {
            return ImportSummary.failed("邮箱配置不完整（需配置 host/username/password）");
        }
        return doImport(tid, cfg, provider);
    }

    // ==================== 定时轮询入口 ====================

    /**
     * 定时轮询所有 ACTIVE 且 mail.import.enabled=true 的租户。
     * @return 本次轮询所有租户合计导入数
     */
    public int pollAllTenants(String provider) {
        List<SysTenant> tenants = sysTenantRepository.findByStatus("ACTIVE");
        int total = 0;
        for (SysTenant t : tenants) {
            try {
                ImportSummary s = importForTenant(t.getId(), provider);
                if (s.success) {
                    total += s.imported;
                }
                if (s.imported > 0 || s.failed > 0) {
                    log.info("定时轮询: tenantId={}, name={}, imported={}, skipped={}, failed={}",
                            t.getId(), t.getTenantName(), s.imported, s.skipped, s.failed);
                }
            } catch (Exception e) {
                log.error("定时轮询租户异常: tenantId={}", t.getId(), e);
            }
        }
        return total;
    }

    /**
     * 单租户导入（定时轮询用）：受 mail.import.enabled 开关控制。
     */
    public ImportSummary importForTenant(Long tenantId, String provider) {
        TenantContext.setTenantId(tenantId);
        try {
            boolean enabled = configService.getBoolean("mail.import.enabled", false);
            if (!enabled) {
                return ImportSummary.skipped("邮件导入未启用");
            }
            MailConfig cfg = loadMailConfig();
            if (!cfg.isComplete()) {
                log.warn("租户 {} 邮箱配置不完整，跳过轮询", tenantId);
                return ImportSummary.skipped("邮箱配置不完整");
            }
            return doImport(tenantId, cfg, provider);
        } finally {
            TenantContext.clear();
        }
    }

    // ==================== 连接测试 ====================

    /**
     * 测试当前租户邮箱连接：连接 + 打开 folder + 返回邮件总数与未读数。
     */
    public Map<String, Object> testConnection() {
        Map<String, Object> result = new LinkedHashMap<>();
        Long tid = TenantContext.getTenantId();
        if (tid == null) {
            result.put("success", false);
            result.put("message", "无法获取租户信息");
            return result;
        }
        TenantContext.setTenantId(tid);
        Store store = null;
        Folder folder = null;
        try {
            MailConfig cfg = loadMailConfig();
            if (!cfg.isComplete()) {
                result.put("success", false);
                result.put("message", "邮箱配置不完整（需配置 host/username/password）");
                return result;
            }
            store = connect(cfg);
            folder = store.getFolder(cfg.folder());
            if (!folder.exists()) {
                result.put("success", false);
                result.put("message", "文件夹不存在: " + cfg.folder());
                return result;
            }
            folder.open(Folder.READ_ONLY);
            int total = folder.getMessageCount();
            int unread = folder.getUnreadMessageCount();
            result.put("success", true);
            result.put("message", "连接成功");
            result.put("folder", cfg.folder());
            result.put("totalMessages", total);
            result.put("unreadMessages", unread);
            return result;
        } catch (Exception e) {
            log.warn("邮箱连接测试失败: tenantId={}", tid, e);
            result.put("success", false);
            result.put("message", "连接失败: " + e.getMessage());
            return result;
        } finally {
            closeQuietly(folder, store);
        }
    }

    /** 导入历史（最新 100 条），供管理端展示 */
    public List<EmailImportLog> listLogs(Long tenantId) {
        return importLogRepository.findTop100ByTenantIdOrderByCreatedAtDesc(tenantId);
    }

    /** 当前租户某队列状态的任务数（前端轮询进度） */
    public long countImportStatus(Long tenantId, String status) {
        return importLogRepository.countByTenantIdAndImportStatus(tenantId, status);
    }

    /**
     * 强制重新处理：对 MANUAL_REVIEW / SKIPPED_NON_RESUME / FAILED 的导入记录重新入队解析。
     * 跳过分类器。无 Resume 则从保留的 filePath 重建 Resume；有则重置为 QUEUED。
     * 使用悲观写锁防止并发创建孤儿 Resume；@Transactional 保证 Resume/Log 一致。
     * 由 MailResumeParseWorker 自动消费。
     */
    @Transactional
    public Map<String, Object> reprocessLog(Long logId) {
        Map<String, Object> result = new LinkedHashMap<>();
        Long tid = TenantContext.getTenantId();
        if (tid == null) {
            result.put("success", false);
            result.put("message", "无法获取租户信息，请重新登录");
            return result;
        }
        // 悲观写锁：同一 log 的并发请求串行化，防止重复创建 Resume
        EmailImportLog logEntry = importLogRepository.findByIdAndTenantIdForUpdate(logId, tid).orElse(null);
        if (logEntry == null) {
            result.put("success", false);
            result.put("message", "导入记录不存在");
            return result;
        }
        String status = logEntry.getImportStatus();
        // COMPLETED 允许重新处理：当关联 Resume 被删除时，可从保留文件重建
        if (!Set.of("MANUAL_REVIEW", "SKIPPED_NON_RESUME", "FAILED", "COMPLETED").contains(status)) {
            result.put("success", false);
            result.put("message", "当前状态(" + status + ")不支持重新处理");
            return result;
        }

        // 无关联简历（被拒/未建）：从保留的文件重建 Resume
        if (logEntry.getResumeId() == null) {
            String fp = logEntry.getFilePath();
            if (fp == null || fp.isEmpty() || !Files.exists(Paths.get(fp))) {
                result.put("success", false);
                result.put("message", "原附件文件已清理，请让候选人重发一封新邮件");
                return result;
            }
            Resume resume = new Resume();
            resume.setFileName(logEntry.getAttachmentName());
            resume.setFilePath(fp);
            resume.setStatus("QUEUED");
            resume.setTenantId(tid);
            if (logEntry.getSender() != null && logEntry.getSender().contains("@")) {
                resume.setEmail(extractEmailAddress(logEntry.getSender()));
            }
            resume = resumeRepository.save(resume);
            logEntry.setResumeId(resume.getId());
        } else {
            // 已有简历（FAILED 等）：检查 Resume 是否存在，缺失则从 filePath 重建
            Resume resume = resumeRepository.findByIdAndTenantId(logEntry.getResumeId(), tid)
                    .orElseGet(() -> resumeRepository
                            .findByIdAndTenantIdIncludingDeleted(logEntry.getResumeId(), tid)
                            .orElse(null));
            if (resume == null) {
                String fp = logEntry.getFilePath();
                if (fp == null || fp.isEmpty() || !Files.exists(Paths.get(fp))) {
                    result.put("success", false);
                    result.put("message", "关联简历已删除且原附件文件已清理，请让候选人重发一封新邮件");
                    return result;
                }
                resume = new Resume();
                resume.setFileName(logEntry.getAttachmentName());
                resume.setFilePath(fp);
                resume.setStatus("QUEUED");
                resume.setTenantId(tid);
                if (logEntry.getSender() != null && logEntry.getSender().contains("@")) {
                    resume.setEmail(extractEmailAddress(logEntry.getSender()));
                }
                resume = resumeRepository.save(resume);
                logEntry.setResumeId(resume.getId());
            } else {
                if (resume.getLifecycleStatus() == LifecycleStatus.DELETED) {
                    resume.setLifecycleStatus(LifecycleStatus.ACTIVE);
                    resume.setDeletedAt(null);
                    resume.setDeletedBy(null);
                    resume.setDeleteReason(null);
                }
                resume.setStatus("QUEUED");
                resumeRepository.save(resume);
            }
        }

        logEntry.setImportStatus("QUEUED");
        logEntry.setParseAttempts(0);
        logEntry.setNextAttemptAt(LocalDateTime.now());
        logEntry.setFailReason(null);
        importLogRepository.save(logEntry);
        log.info("导入记录已强制重新入队: logId={}, resumeId={}, 原状态={}", logId, logEntry.getResumeId(), status);

        result.put("success", true);
        result.put("message", "已重新入队，后台将重新解析");
        result.put("resumeId", logEntry.getResumeId());
        return result;
    }

    // ==================== 核心导入逻辑 ====================

    private ImportSummary doImport(Long tenantId, MailConfig cfg, String provider) {
        Store store = null;
        Folder folder = null;
        ImportSummary summary = new ImportSummary();
        try {
            store = connect(cfg);
            log.info("租户 {} IMAP 连接成功: {}", tenantId, cfg.username());

            folder = store.getFolder(cfg.folder());
            if (!folder.exists()) {
                return ImportSummary.failed("文件夹不存在: " + cfg.folder());
            }
            folder.open(Folder.READ_WRITE);

            // 仅取未读邮件，避免重复处理已导入邮件
            Message[] unread = folder.search(new FlagTerm(new Flags(Flags.Flag.SEEN), false));
            List<Message> sorted = new ArrayList<>(Arrays.asList(unread));
            sorted.sort((a, b) -> {
                try {
                    Date da = a.getSentDate(), db = b.getSentDate();
                    if (da == null && db == null) return 0;
                    if (da == null) return 1;
                    if (db == null) return -1;
                    return da.compareTo(db); // 最早投递优先，保证稳定 FIFO
                } catch (MessagingException e) { return 0; }
            });
            if (sorted.size() > maxPerPoll) {
                sorted = sorted.subList(0, maxPerPoll);
            }
            log.info("租户 {} 待处理未读邮件 {} 封（上限 {}）", tenantId, sorted.size(), maxPerPoll);

            for (Message msg : sorted) {
                try {
                    processMessage(tenantId, cfg, msg, provider, summary);
                } catch (Exception e) {
                    log.error("处理邮件失败: tenantId={}", tenantId, e);
                    summary.failed++;
                }
            }
            summary.success = true;
            summary.message = String.format("拉取完成：已入队 %d，跳过 %d，失败 %d（后台按投递顺序逐份解析）",
                    summary.imported, summary.skipped, summary.failed);
            return summary;
        } catch (Exception e) {
            log.error("IMAP 导入失败: tenantId={}", tenantId, e);
            return ImportSummary.failed("IMAP 连接/读取失败: " + e.getMessage());
        } finally {
            closeQuietly(folder, store);
        }
    }

    private void processMessage(Long tenantId, MailConfig cfg, Message msg,
                                String provider, ImportSummary summary) throws Exception {
        long uid = ((UIDFolder) msg.getFolder()).getUID(msg);
        String subject = decodeText(msg.getSubject());
        String sender = extractSender(msg);
        LocalDateTime sentDate = msg.getSentDate() != null
                ? LocalDateTime.ofInstant(msg.getSentDate().toInstant(), ZoneId.systemDefault())
                : LocalDateTime.now();

        // 主题过滤
        if (!cfg.subjectFilter().isEmpty()
                && (subject == null || !subject.toLowerCase().contains(cfg.subjectFilter().toLowerCase()))) {
            log.debug("主题不匹配过滤器，跳过: uid={}, subject={}, filter={}", uid, subject, cfg.subjectFilter());
            if (!importLogRepository.existsByTenantIdAndMessageUidAndAttachmentName(tenantId, uid, NO_ATTACHMENT)) {
                saveLog(tenantId, uid, subject, sender, sentDate, NO_ATTACHMENT, null,
                        "SKIPPED_SUBJECT", "主题不包含过滤词: " + cfg.subjectFilter());
            }
            summary.skipped++;
            markSeen(msg);
            return;
        }

        List<Attachment> attachments = extractAttachments(msg);
        if (attachments.isEmpty()) {
            // 记录无附件，避免每次轮询重复解析该邮件
            if (!importLogRepository.existsByTenantIdAndMessageUidAndAttachmentName(tenantId, uid, NO_ATTACHMENT)) {
                saveLog(tenantId, uid, subject, sender, sentDate, NO_ATTACHMENT, null, "SKIPPED_NO_ATTACHMENT", null);
            }
            summary.skipped++;
            markSeen(msg);
            return;
        }

        for (Attachment att : attachments) {
            try {
                processAttachment(tenantId, cfg, uid, subject, sender, sentDate, att, provider, summary);
            } catch (Exception e) {
                log.error("处理附件失败: uid={}, attachment={}", uid, att.fileName(), e);
                summary.failed++;
            }
        }
        markSeen(msg);
    }

    private void processAttachment(Long tenantId, MailConfig cfg, long uid, String subject, String sender,
                                   LocalDateTime sentDate, Attachment att, String provider,
                                   ImportSummary summary) throws Exception {
        // 快速幂等检查（常见路径，避免无谓落库）
        if (importLogRepository.existsByTenantIdAndMessageUidAndAttachmentName(tenantId, uid, att.fileName())) {
            log.debug("附件已导入过，跳过: uid={}, attachment={}", uid, att.fileName());
            summary.skipped++;
            return;
        }

        // 类型校验
        String ext = getExtension(att.fileName());
        if (!ScreeningService.ALLOWED_EXTENSIONS.contains(ext.toLowerCase())) {
            saveLog(tenantId, uid, subject, sender, sentDate, att.fileName(), null,
                    "SKIPPED_UNSUPPORTED", "不支持的附件类型: " + ext);
            summary.skipped++;
            return;
        }
        // 大小校验
        if (att.data().length > ScreeningService.MAX_FILE_SIZE) {
            String reason = "附件过大: " + (att.data().length / 1024 / 1024) + "MB";
            saveLog(tenantId, uid, subject, sender, sentDate, att.fileName(), null, "FAILED", reason);
            summary.failed++;
            return;
        }

        // 抢占幂等记录：用唯一约束作并发锁，防止"手动+定时"并发时为同一附件创建两份简历。
        // saveAndFlush 立即落库触发唯一约束；并发方抛 DataIntegrityViolationException -> 跳过。
        EmailImportLog lock = newLog(tenantId, uid, subject, sender, sentDate, att.fileName());
        lock.setImportStatus("CHECKING");
        EmailImportLog logEntry;
        try {
            logEntry = importLogRepository.saveAndFlush(lock);
        } catch (DataIntegrityViolationException e) {
            log.debug("附件被并发导入，跳过: uid={}, attachment={}", uid, att.fileName());
            summary.skipped++;
            return;
        }

        // 占位成功 -> 落盘 + 建 Resume（失败则回填 FAILED，避免占位记录导致下次永久跳过）
        Path filePath = null;
        Long resumeId;
        try {
            Path uploadPath = Paths.get(uploadDir, String.valueOf(tenantId));
            if (!Files.exists(uploadPath)) Files.createDirectories(uploadPath);
            String savedName = UUID.randomUUID() + "_" + sanitizeFileName(att.fileName());
            filePath = uploadPath.resolve(savedName);
            Files.write(filePath, att.data(), StandardOpenOption.CREATE_NEW);
            logEntry.setFilePath(filePath.toString()); // 保留路径，供人工“重新处理”
            log.info("邮件附件已保存: tenantId={}, file={}, size={}", tenantId, savedName, att.data().length);

            // 只做本地文本提取和确定性规则判断，不调用 AI。
            String extractedText = resumeParserService.parse(filePath.toFile());
            ResumeAttachmentClassifier.Decision decision = attachmentClassifier.classify(
                    att.fileName(), subject, extractedText, null);
            if (!decision.isResume()) {
                // 不删文件，标记人工复核；HR 可在导入历史点“重新处理”强制入队（跳过分类器）
                logEntry.setImportStatus("MANUAL_REVIEW");
                logEntry.setFailReason(truncate(decision.reason(), 500));
                logEntry.setProvider(provider);
                logEntry.setAutoScreen(cfg.autoScreen());
                importLogRepository.save(logEntry);
                summary.skipped++;
                log.info("邮件附件需人工复核: uid={}, attachment={}, score={}, reason={}",
                        uid, att.fileName(), decision.score(), decision.reason());
                return;
            }

            // 发件人邮箱作为候选 email 提示（LLM 解析时若提取到会覆盖）
            Resume resume = new Resume();
            resume.setFileName(att.fileName());
            resume.setFilePath(filePath.toString());
            resume.setStatus("QUEUED");
            resume.setTenantId(tenantId);
            if (sender != null && sender.contains("@")) {
                resume.setEmail(extractEmailAddress(sender));
            }
            resume = resumeRepository.save(resume);
            resumeId = resume.getId();
        } catch (Exception e) {
            // 不删文件（保留供重新处理），记录失败原因
            logEntry.setImportStatus("FAILED");
            logEntry.setFailReason(truncate(e.getMessage(), 500));
            logEntry.setProvider(provider);
            logEntry.setAutoScreen(cfg.autoScreen());
            importLogRepository.save(logEntry);
            log.error("落盘/建简历失败: uid={}, attachment={}", uid, att.fileName(), e);
            summary.failed++;
            return;
        }

        // 回填 resumeId 到占位记录
        logEntry.setResumeId(resumeId);
        logEntry.setImportStatus("QUEUED");
        logEntry.setProvider(provider);
        logEntry.setAutoScreen(cfg.autoScreen());
        logEntry.setParseAttempts(0);
        logEntry.setNextAttemptAt(LocalDateTime.now());
        importLogRepository.save(logEntry);
        summary.imported++;
        summary.importedResumeIds.add(resumeId);
    }

    // ==================== IMAP 工具 ====================

    private Store connect(MailConfig cfg) throws MessagingException {
        Properties props = new Properties();
        props.put("mail.store.protocol", "imaps");
        props.put("mail.imaps.host", cfg.host());
        props.put("mail.imaps.port", String.valueOf(cfg.port()));
        // SSL 校验：ssl-strict=true 时用 JDK 默认严格校验（正式证书）；
        // false（默认）放宽以兼容企业自签证书（信任所有主机、跳过身份校验）。
        if (!cfg.sslStrict()) {
            props.put("mail.imaps.ssl.checkserveridentity", "false");
            props.put("mail.imaps.ssl.trust", "*");
        }
        props.put("mail.imaps.connectiontimeout", "15000");
        props.put("mail.imaps.timeout", "30000");
        Session session = Session.getInstance(props);
        Store store = session.getStore("imaps");
        store.connect(cfg.host(), cfg.port(), cfg.username(), cfg.password());
        return store;
    }

    private void markSeen(Message msg) {
        try {
            msg.setFlag(Flags.Flag.SEEN, true);
        } catch (Exception e) {
            log.debug("设置 SEEN 标记失败: {}", e.getMessage());
        }
    }

    private void closeQuietly(Folder folder, Store store) {
        try { if (folder != null && folder.isOpen()) folder.close(false); } catch (Exception ignored) {}
        try { if (store != null && store.isConnected()) store.close(); } catch (Exception ignored) {}
    }

    private List<Attachment> extractAttachments(Message msg) throws Exception {
        List<Attachment> result = new ArrayList<>();
        Object content = msg.getContent();
        if (content instanceof Multipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) {
                collectAttachments(multipart.getBodyPart(i), result);
            }
        }
        return result;
    }

    private void collectAttachments(BodyPart part, List<Attachment> result) throws Exception {
        String disp = part.getDisposition();
        String fileName = part.getFileName();
        if (fileName != null) fileName = decodeText(fileName);

        boolean isAttachment = (disp != null && disp.equalsIgnoreCase(Part.ATTACHMENT))
                || (fileName != null && !fileName.isEmpty()
                        && (disp == null || !disp.equalsIgnoreCase(Part.INLINE)));

        if (isAttachment) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            part.getDataHandler().writeTo(baos);
            result.add(new Attachment(fileName, baos.toByteArray()));
            return;
        }
        // 嵌套 multipart（转发邮件等）
        Object c = part.getContent();
        if (c instanceof Multipart nested) {
            for (int i = 0; i < nested.getCount(); i++) {
                collectAttachments(nested.getBodyPart(i), result);
            }
        }
    }

    private String extractSender(Message msg) throws MessagingException {
        Address[] from = msg.getFrom();
        if (from == null || from.length == 0) return "";
        if (from[0] instanceof InternetAddress ia) {
            String name = ia.getPersonal();
            String addr = ia.getAddress();
            if (name != null && !name.isEmpty() && addr != null) return name + " <" + addr + ">";
            return addr != null ? addr : from[0].toString();
        }
        return from[0].toString();
    }

    private String extractEmailAddress(String sender) {
        int lt = sender.indexOf('<'), gt = sender.indexOf('>');
        if (lt >= 0 && gt > lt) return sender.substring(lt + 1, gt).trim();
        return sender.trim();
    }

    private String decodeText(String text) {
        if (text == null) return null;
        try {
            return MimeUtility.decodeText(text);
        } catch (Exception e) {
            return text;
        }
    }

    private String getExtension(String fileName) {
        if (fileName == null || !fileName.contains(".")) return "";
        return fileName.substring(fileName.lastIndexOf('.') + 1);
    }

    private String sanitizeFileName(String fileName) {
        if (fileName == null) return "unknown";
        return fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() > max ? s.substring(0, max) : s;
    }

    private EmailImportLog newLog(Long tenantId, long uid, String subject, String sender,
                                  LocalDateTime sentDate, String attachmentName) {
        EmailImportLog entry = new EmailImportLog();
        entry.setTenantId(tenantId);
        entry.setMessageUid(uid);
        entry.setMessageSubject(truncate(subject, 500));
        entry.setSender(truncate(sender, 200));
        entry.setAttachmentName(truncate(attachmentName, 300));
        entry.setMessageDate(sentDate);
        return entry;
    }

    private void saveLog(Long tenantId, long uid, String subject, String sender, LocalDateTime sentDate,
                         String attachmentName, Long resumeId, String status, String failReason) {
        try {
            EmailImportLog entry = newLog(tenantId, uid, subject, sender, sentDate, attachmentName);
            entry.setResumeId(resumeId);
            entry.setImportStatus(status);
            entry.setFailReason(truncate(failReason, 500));
            importLogRepository.save(entry);
        } catch (Exception e) {
            // 唯一约束冲突（并发/重复）属预期，降级为 warning
            log.warn("写导入日志失败（可能重复）: uid={}, attachment={}", uid, attachmentName);
        }
    }

    // ==================== 内部数据结构 ====================

    private record MailConfig(String host, int port, String username, String password,
                              String folder, String subjectFilter, boolean autoScreen, boolean sslStrict) {
        boolean isComplete() {
            return host != null && !host.isEmpty()
                    && username != null && !username.isEmpty()
                    && password != null && !password.isEmpty();
        }
    }

    private record Attachment(String fileName, byte[] data) {}

    public static class ImportSummary {
        public boolean success;
        public String message;
        public int imported;
        public int skipped;
        public int failed;
        public List<Long> importedResumeIds = new ArrayList<>();

        static ImportSummary failed(String msg) {
            ImportSummary s = new ImportSummary();
            s.success = false;
            s.message = msg;
            return s;
        }

        static ImportSummary skipped(String msg) {
            ImportSummary s = new ImportSummary();
            s.success = true;
            s.message = msg;
            return s;
        }
    }
}
