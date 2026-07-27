package com.hr.screener.jdy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hr.screener.config.ConfigService;
import com.hr.screener.entity.Resume;
import com.hr.screener.entity.ScreeningResult;
import com.hr.screener.repository.ResumeRepository;
import com.hr.screener.service.ScreeningService;
import com.hr.screener.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 简道云 Webhook 异步处理器
 *
 * 独立 Service Bean，避免 JdyWebhookController 内部自调用导致 @Async 代理失效。
 * Spring 的 @Async 依赖 AOP 代理：同类内 this.method() 调用不走代理，注解不生效。
 * 将异步方法拆到独立 Bean 后，Controller 通过注入的代理对象调用即可生效。
 */
@Slf4j
@Service
public class JdyAsyncProcessor {

    private final ConfigService configService;
    private final JdyApiClient jdyApiClient;
    private final ScreeningService screeningService;
    private final ResumeRepository resumeRepository;
    private final ObjectMapper mapper = new ObjectMapper();

    public JdyAsyncProcessor(ConfigService configService, JdyApiClient jdyApiClient,
                             ScreeningService screeningService, ResumeRepository resumeRepository) {
        this.configService = configService;
        this.jdyApiClient = jdyApiClient;
        this.screeningService = screeningService;
        this.resumeRepository = resumeRepository;
    }

    @Async("taskExecutor")
    public void processResumeAsync(String dataId, String entryId, JsonNode formData) {
        try {
            processResume(dataId, entryId, formData);
        } catch (Exception e) {
            log.error("异步处理简历失败: dataId={}", dataId, e);
        }
    }

    /**
     * 同步处理一条简道云简历，供可靠任务 Worker 调用。
     * 只有完整完成下载、解析、筛选及回写后才返回本地简历 ID。
     */
    public Long processResume(String dataId, String entryId, JsonNode formData) throws Exception {
        log.info("开始处理简道云简历: dataId={}", dataId);

        String fieldMappingStr = configService.getString(
                "jdy.form.resume.field-mapping", "");
        if (fieldMappingStr.isBlank()) {
            throw new IllegalStateException("未配置简道云简历字段映射");
        }
        JsonNode fieldMapping = mapper.readTree(fieldMappingStr);
        String attachmentFieldId = fieldMapping.path("widget_attachment").asText();
        if (attachmentFieldId.isBlank()) {
            throw new IllegalStateException("字段映射缺少 widget_attachment");
        }

        String configuredEntryId = configService.getString(
                "jdy.form.resume.entry-id", "");
        if (!configuredEntryId.isBlank() && !configuredEntryId.equals(entryId)) {
            throw new IllegalArgumentException("简道云 entry_id 与租户配置不匹配");
        }

        JdyApiClient.DownloadedAttachment attachment = jdyApiClient.downloadAttachment(
                entryId, dataId, attachmentFieldId, formData);
        Resume created = screeningService.uploadExternalResume(
                attachment.content(), attachment.fileName(), null);
        screeningService.doParse(created.getId(), created.getFilePath(), created.getFileName(), null);

        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            throw new IllegalStateException("简道云处理任务缺少租户上下文");
        }
        Resume parsed = resumeRepository.findByIdAndTenantId(created.getId(), tenantId)
                .orElseThrow(() -> new IllegalStateException("简道云简历解析后记录不存在"));
        if (!"PARSED".equals(parsed.getStatus())) {
            throw new IllegalStateException("简道云简历解析失败，状态=" + parsed.getStatus());
        }

        List<ScreeningResult> results = "DUPLICATE".equals(parsed.getDedupStatus())
                ? List.of()
                : screeningService.screenResumeAgainstAllJobs(parsed.getId(), null);
        Map<String, Object> writeBack = buildWriteBack(fieldMapping, parsed, results);
        if (!writeBack.isEmpty()) {
            jdyApiClient.updateFormData(entryId, dataId, writeBack);
        }
        log.info("简道云简历处理完成: dataId={}, resumeId={}, screeningCount={}",
                dataId, parsed.getId(), results.size());
        return parsed.getId();
    }

    private Map<String, Object> buildWriteBack(JsonNode mapping, Resume resume,
                                               List<ScreeningResult> results) {
        Map<String, Object> data = new HashMap<>();
        ScreeningResult best = results.stream()
                .max(Comparator.comparingInt(ScreeningResult::getTotalScore))
                .orElse(null);
        if (best != null) {
            putMapped(data, mapping, "widget_ai_score", best.getTotalScore());
            putMapped(data, mapping, "widget_recommendation", best.getRecommendation());
            putMapped(data, mapping, "widget_matched_skills", best.getMatchedSkills());
            putMapped(data, mapping, "widget_missing_skills", best.getMissingSkills());
            putMapped(data, mapping, "widget_analysis_report", best.getSummary());
            putMapped(data, mapping, "widget_keyword_match", best.getKeywordMatch());
            putMapped(data, mapping, "widget_keyword_score", best.getKeywordScore());
        }
        putMapped(data, mapping, "widget_dedup_mark", resume.getDedupStatus());
        return data;
    }

    private void putMapped(Map<String, Object> data, JsonNode mapping,
                           String mappingKey, Object value) {
        String fieldId = mapping.path(mappingKey).asText("").trim();
        if (!fieldId.isEmpty() && value != null) {
            data.put(fieldId, value);
        }
    }

}
