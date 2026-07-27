package com.hr.screener.integration.worker;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hr.screener.config.ConfigService;
import com.hr.screener.integration.model.ExternalRecordMapping;
import com.hr.screener.integration.model.IntegrationSyncTask;
import com.hr.screener.integration.repository.ExternalRecordMappingRepository;
import com.hr.screener.integration.service.IntegrationCursorService;
import com.hr.screener.integration.service.IntegrationTaskService;
import com.hr.screener.jdy.JdyApiClient;
import com.hr.screener.jdy.JdyAsyncProcessor;
import com.hr.screener.repository.ResumeRepository;
import com.hr.screener.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Optional;

@Slf4j
@Component
public class JdyPullTaskWorker {

    private static final String CONNECTOR = "JIANDAOYUN";
    private static final String TASK_TYPE = "PULL_RESUME";
    private static final String OBJECT_TYPE = "RESUME";
    private static final int MAX_PAGES_PER_TASK = 10_000;

    private final IntegrationTaskService taskService;
    private final ConfigService configService;
    private final JdyApiClient client;
    private final JdyAsyncProcessor processor;
    private final ExternalRecordMappingRepository mappings;
    private final ResumeRepository resumes;
    private final IntegrationCursorService cursorService;

    public JdyPullTaskWorker(IntegrationTaskService taskService,
                             ConfigService configService,
                             JdyApiClient client,
                             JdyAsyncProcessor processor,
                             ExternalRecordMappingRepository mappings,
                             ResumeRepository resumes,
                             IntegrationCursorService cursorService) {
        this.taskService = taskService;
        this.configService = configService;
        this.client = client;
        this.processor = processor;
        this.mappings = mappings;
        this.resumes = resumes;
        this.cursorService = cursorService;
    }

    @Scheduled(fixedDelayString = "${app.integration-worker-interval:2000}")
    public void poll() {
        runOnce();
    }

    /**
     * 领取并执行一个待处理任务。返回 false 表示当前没有可领取任务。
     */
    public boolean runOnce() {
        Optional<IntegrationSyncTask> claimed = taskService.claimNextReady(
                CONNECTOR, TASK_TYPE, LocalDateTime.now());
        if (claimed.isEmpty()) return false;

        IntegrationSyncTask task = claimed.get();
        TenantContext.setTenantId(task.getTenantId());
        try {
            pull(task);
            taskService.markSucceeded(task.getId());
        } catch (Exception e) {
            String message = safeMessage(e);
            log.error("简道云拉取任务失败: taskId={}, tenantId={}",
                    task.getId(), task.getTenantId(), e);
            taskService.markExecutionFailed(task.getId(), "JIANDAOYUN_PULL_FAILED", message,
                    LocalDateTime.now().plusMinutes(1));
        } finally {
            TenantContext.clear();
        }
        return true;
    }

    private void pull(IntegrationSyncTask task) throws Exception {
        String entryId = configService.getString("jdy.form.resume.entry-id", "").trim();
        if (entryId.isBlank()) {
            throw new IllegalStateException("未配置简道云简历表单 entryId");
        }
        String attachmentFieldId = attachmentFieldId();
        int batchSize = Math.max(1, Math.min(100,
                configService.getInt("jdy.pull.batch-size", 50)));
        boolean scheduled = "SCHEDULED".equalsIgnoreCase(task.getTriggerType());

        String cursor = scheduled ? cursorService.getCursor(CONNECTOR, OBJECT_TYPE) : "";
        for (int pageNumber = 0; pageNumber < MAX_PAGES_PER_TASK; pageNumber++) {
            JsonNode response = client.listFormData(entryId, batchSize, cursor);
            JsonNode records = records(response);
            if (records.isEmpty()) return;

            String nextCursor = cursor;
            for (JsonNode record : records) {
                String dataId = dataId(record);
                processRecord(task.getTenantId(), entryId, dataId, record, attachmentFieldId);
                nextCursor = dataId;
            }

            if (nextCursor.isBlank() || nextCursor.equals(cursor)) {
                throw new IllegalStateException("简道云分页游标未推进");
            }
            if (scheduled) {
                cursorService.saveCursor(
                        CONNECTOR, OBJECT_TYPE, nextCursor, LocalDateTime.now());
            }
            if (records.size() < batchSize) return;
            cursor = nextCursor;
        }
        throw new IllegalStateException("简道云拉取超过单任务最大分页数");
    }

    private void processRecord(Long tenantId, String entryId, String dataId, JsonNode record,
                               String attachmentFieldId) throws Exception {
        String hash = sourceContentHash(record, attachmentFieldId);
        Optional<ExternalRecordMapping> existing =
                mappings.findByTenantIdAndConnectorTypeAndObjectTypeAndExternalId(
                        tenantId, CONNECTOR, OBJECT_TYPE, dataId);

        if (existing.isPresent()
                && hash.equals(existing.get().getContentHash())
                && resumes.findByIdAndTenantId(existing.get().getLocalId(), tenantId).isPresent()) {
            log.debug("跳过未变化的简道云简历: tenantId={}, dataId={}", tenantId, dataId);
            return;
        }

        Long localResumeId = processor.processResume(dataId, entryId, record);
        ExternalRecordMapping mapping = existing.orElseGet(ExternalRecordMapping::new);
        mapping.setConnectorType(CONNECTOR);
        mapping.setObjectType(OBJECT_TYPE);
        mapping.setExternalId(dataId);
        mapping.setExternalVersion(externalVersion(record));
        mapping.setContentHash(hash);
        mapping.setLocalType("RESUME");
        mapping.setLocalId(localResumeId);
        mapping.setTombstone(false);
        mappings.save(mapping);
    }

    private String attachmentFieldId() throws Exception {
        String mappingJson = configService.getString("jdy.form.resume.field-mapping", "");
        if (mappingJson.isBlank()) {
            throw new IllegalStateException("未配置简道云简历字段映射");
        }
        String fieldId = new ObjectMapper().readTree(mappingJson)
                .path("widget_attachment").asText("").trim();
        if (fieldId.isBlank()) {
            throw new IllegalStateException("字段映射缺少 widget_attachment");
        }
        return fieldId;
    }

    private JsonNode records(JsonNode response) {
        if (response == null || response.isNull()) {
            throw new IllegalStateException("简道云列表响应为空");
        }
        if (response.isArray()) return response;
        if (response.path("data").isArray()) return response.path("data");
        if (response.path("data_list").isArray()) return response.path("data_list");
        throw new IllegalStateException("简道云列表响应格式不受支持");
    }

    private String dataId(JsonNode record) {
        String dataId = firstText(record, "_id", "data_id", "id");
        if (dataId.isBlank()) {
            throw new IllegalStateException("简道云记录缺少数据 ID");
        }
        return dataId;
    }

    private String externalVersion(JsonNode record) {
        String version = firstText(record, "updatedAt", "_updatedAt", "updateTime");
        return version.isBlank() ? null : version;
    }

    private String firstText(JsonNode node, String... names) {
        for (String name : names) {
            String value = node.path(name).asText("").trim();
            if (!value.isBlank()) return value;
        }
        return "";
    }

    static String sourceContentHash(JsonNode record, String attachmentFieldId) {
        if (record == null || attachmentFieldId == null || attachmentFieldId.isBlank()) {
            throw new IllegalArgumentException("简道云附件字段不能为空");
        }
        return contentHash(record.path(attachmentFieldId));
    }

    static String contentHash(JsonNode record) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(
                    digest.digest(record.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("无法计算简道云记录摘要", e);
        }
    }

    private String safeMessage(Exception e) {
        String message = e.getMessage();
        if (message == null || message.isBlank()) message = e.getClass().getSimpleName();
        return message.length() <= 1000 ? message : message.substring(0, 1000);
    }
}
