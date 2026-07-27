package com.hr.screener.mail;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.annotation.SaMode;
import com.hr.screener.config.ConfigService;
import com.hr.screener.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 邮件导入接口
 *
 * - GET  /api/mail/config  获取当前租户邮箱配置（密码脱敏）
 * - PUT  /api/mail/config  保存邮箱配置
 * - POST /api/mail/test    测试 IMAP 连接
 * - POST /api/mail/import  立即拉取邮件（手动触发）
 * - GET  /api/mail/logs    导入历史
 *
 * 写操作需 HR_MANAGER 及以上角色。
 */
@Slf4j
@RestController
@RequestMapping("/api/mail")
public class EmailImportController {

    private final EmailImportService emailImportService;
    private final EmailImportTaskExecutor importTaskExecutor;
    private final ConfigService configService;

    public EmailImportController(EmailImportService emailImportService,
                                 EmailImportTaskExecutor importTaskExecutor,
                                 ConfigService configService) {
        this.emailImportService = emailImportService;
        this.importTaskExecutor = importTaskExecutor;
        this.configService = configService;
    }

    /** 邮箱配置键及其展示元数据（顺序即前端表单顺序） */
    private static final List<Map<String, Object>> CONFIG_SCHEMA = List.of(
            meta("mail.imap.host", "IMAP 服务器地址", "imap.qq.com", false, "text"),
            meta("mail.imap.port", "端口", "993", false, "number"),
            meta("mail.imap.username", "邮箱账号", "hr@company.com", false, "text"),
            meta("mail.imap.password", "授权码/密码", "", true, "password"),
            meta("mail.imap.folder", "收件文件夹", "INBOX", false, "text"),
            meta("mail.imap.ssl-strict", "SSL严格校验（正式证书开启，自签证书关闭）", "false", false, "switch"),
            meta("mail.import.subject-filter", "主题过滤词（可选，仅导入含该词的邮件）", "", false, "text"),
            meta("mail.import.auto-screen", "解析后自动筛选（大量投递建议关闭）", "false", false, "switch"),
            meta("mail.import.enabled", "参与定时轮询", "false", false, "switch")
    );

    private static Map<String, Object> meta(String key, String label, String placeholder,
                                            boolean sensitive, String inputType) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", key);
        m.put("label", label);
        m.put("placeholder", placeholder);
        m.put("sensitive", sensitive);
        m.put("inputType", inputType);
        return m;
    }

    /** 获取当前租户邮箱配置（密码脱敏） */
    @GetMapping("/config")
    public ResponseEntity<List<Map<String, Object>>> getConfig() {
        Long tid = TenantContext.getTenantId();
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> meta : CONFIG_SCHEMA) {
            String key = (String) meta.get("key");
            boolean sensitive = (boolean) meta.get("sensitive");
            String raw = (tid != null) ? configService.getString(key, "") : "";

            Map<String, Object> item = new LinkedHashMap<>(meta);
            item.put("value", configService.maskSensitive(raw, sensitive));
            item.put("configured", raw != null && !raw.isEmpty()
                    && !raw.equals("sk-placeholder") && !raw.equals("placeholder"));
            result.add(item);
        }
        return ResponseEntity.ok(result);
    }

    /** 保存邮箱配置（批量） */
    @PutMapping("/config")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    public ResponseEntity<Map<String, Object>> saveConfig(@RequestBody Map<String, String> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        int saved = 0;
        for (Map<String, Object> meta : CONFIG_SCHEMA) {
            String key = (String) meta.get("key");
            if (!body.containsKey(key)) continue;
            String value = body.get(key);
            // 空值跳过（不覆盖）；脱敏回显值（含 ****）跳过，避免覆盖真实密码
            if (value == null || value.isEmpty() || value.contains("****")) continue;
            configService.setTenantConfig(key, value, (String) meta.get("label"));
            saved++;
        }
        result.put("success", true);
        result.put("saved", saved);
        result.put("message", saved > 0 ? "配置已保存" : "无变更（空值或脱敏回显值已忽略）");
        return ResponseEntity.ok(result);
    }

    /** 测试 IMAP 连接 */
    @PostMapping("/test")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    public ResponseEntity<Map<String, Object>> test() {
        return ResponseEntity.ok(emailImportService.testConnection());
    }

    /** 立即拉取邮件（手动触发，不受定时轮询开关限制） */
    @PostMapping("/import")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    public ResponseEntity<Map<String, Object>> importNow(
            @RequestParam(value = "provider", required = false) String provider) {
        Long tid = TenantContext.getTenantId();
        boolean accepted = importTaskExecutor.submit(tid, provider);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", accepted);
        result.put("running", importTaskExecutor.isRunning(tid));
        result.put("message", accepted
                ? "收件任务已提交，附件检查和入队将在后台进行"
                : "该租户已有收件任务正在执行，请稍后查看导入历史");
        return ResponseEntity.accepted().body(result);
    }

    @GetMapping("/import-status")
    public ResponseEntity<Map<String, Object>> importStatus() {
        Long tid = TenantContext.getTenantId();
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("running", importTaskExecutor.isRunning(tid));
        status.put("parseQueue", importTaskExecutor.parseQueueSummary(tid));

        // 最近的导入结果（消费后清除，避免跨次显示）
        Map<String, Object> lastResult = importTaskExecutor.pollLastResult(tid);
        if (lastResult != null) status.put("lastResult", lastResult);

        // 是否还有活跃的解析任务
        Map<String, Object> pq = importTaskExecutor.parseQueueSummary(tid);
        boolean hasParseJobs = ((Number) pq.getOrDefault("queued", 0)).longValue() > 0
                || ((Number) pq.getOrDefault("processing", 0)).longValue() > 0
                || ((Number) pq.getOrDefault("checking", 0)).longValue() > 0;
        status.put("hasParseJobs", hasParseJobs);
        return ResponseEntity.ok(status);
    }

    /** 导入历史（最新 100 条） */
    @GetMapping("/logs")
    public ResponseEntity<List<Map<String, Object>>> logs() {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.ok(Collections.emptyList());

        List<Map<String, Object>> result = new ArrayList<>();
        for (var entry : emailImportService.listLogs(tid)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", entry.getId());
            item.put("messageSubject", entry.getMessageSubject());
            item.put("sender", entry.getSender());
            item.put("attachmentName", entry.getAttachmentName());
            item.put("messageDate", entry.getMessageDate());
            item.put("resumeId", entry.getResumeId());
            item.put("importStatus", entry.getImportStatus());
            item.put("failReason", entry.getFailReason());
            item.put("parseAttempts", entry.getParseAttempts());
            item.put("nextAttemptAt", entry.getNextAttemptAt());
            item.put("importedAt", entry.getCreatedAt());
            result.add(item);
        }
        return ResponseEntity.ok(result);
    }

    /**
     * 强制重新处理一条导入记录（跳过分类器）。
     * 支持 MANUAL_REVIEW / SKIPPED_NON_RESUME / FAILED 状态：无简历则从保留文件重建，有则重置入队。
     */
    @PostMapping("/logs/{logId}/reprocess")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    public ResponseEntity<Map<String, Object>> reprocess(@PathVariable Long logId) {
        return ResponseEntity.ok(emailImportService.reprocessLog(logId));
    }
}
