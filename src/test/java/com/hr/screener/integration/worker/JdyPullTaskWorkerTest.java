package com.hr.screener.integration.worker;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hr.screener.config.ConfigService;
import com.hr.screener.entity.Resume;
import com.hr.screener.integration.model.ExternalRecordMapping;
import com.hr.screener.integration.model.IntegrationSyncTask;
import com.hr.screener.integration.repository.ExternalRecordMappingRepository;
import com.hr.screener.integration.service.IntegrationCursorService;
import com.hr.screener.integration.service.IntegrationTaskService;
import com.hr.screener.jdy.JdyApiClient;
import com.hr.screener.jdy.JdyAsyncProcessor;
import com.hr.screener.repository.ResumeRepository;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JdyPullTaskWorkerTest {

    @Mock private IntegrationTaskService taskService;
    @Mock private ConfigService configService;
    @Mock private JdyApiClient client;
    @Mock private JdyAsyncProcessor processor;
    @Mock private ExternalRecordMappingRepository mappings;
    @Mock private ResumeRepository resumes;
    @Mock private IntegrationCursorService cursorService;

    private JdyPullTaskWorker worker;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        worker = new JdyPullTaskWorker(
                taskService, configService, client, processor, mappings, resumes, cursorService);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void sourceHashIgnoresAiWriteBackFields() throws Exception {
        JsonNode beforeWriteBack = mapper.readTree("{\"attachment-field\":[{\"name\":\"resume.pdf\",\"url\":\"https://files/1\"}],\"score-field\":10}");
        JsonNode afterWriteBack = mapper.readTree("{\"attachment-field\":[{\"name\":\"resume.pdf\",\"url\":\"https://files/1\"}],\"score-field\":95,\"report-field\":\"recommended\"}");

        assertEquals(
                JdyPullTaskWorker.sourceContentHash(beforeWriteBack, "attachment-field"),
                JdyPullTaskWorker.sourceContentHash(afterWriteBack, "attachment-field"));
    }

    @Test
    void pullsNewRecordPersistsMappingAndCompletesTask() throws Exception {
        IntegrationSyncTask task = runningTask(10L, 7L);
        JsonNode page = mapper.readTree("[{\"_id\":\"data-1\",\"updatedAt\":\"2026-07-24 10:00:00\",\"widget_attachment\":[]}]");
        when(taskService.claimNextReady(eq("JIANDAOYUN"), eq("PULL_RESUME"), any(LocalDateTime.class)))
                .thenReturn(Optional.of(task));
        when(configService.getString("jdy.form.resume.entry-id", "")).thenReturn("entry-1");
        when(configService.getInt("jdy.pull.batch-size", 50)).thenReturn(50);
        when(client.listFormData("entry-1", 50, "")).thenReturn(page);
        when(mappings.findByTenantIdAndConnectorTypeAndObjectTypeAndExternalId(
                7L, "JIANDAOYUN", "RESUME", "data-1")).thenReturn(Optional.empty());
        when(processor.processResume("data-1", "entry-1", page.get(0))).thenReturn(91L);

        assertTrue(worker.runOnce());

        ArgumentCaptor<ExternalRecordMapping> mapping = ArgumentCaptor.forClass(ExternalRecordMapping.class);
        verify(mappings).save(mapping.capture());
        assertEquals("data-1", mapping.getValue().getExternalId());
        assertEquals(91L, mapping.getValue().getLocalId());
        verify(taskService).markSucceeded(10L);
        assertNull(TenantContext.getTenantId());
    }

    @Test
    void reimportsMappedRecordWhenLocalResumeWasDeleted() throws Exception {
        IntegrationSyncTask task = runningTask(11L, 7L);
        JsonNode page = mapper.readTree("[{\"_id\":\"data-1\",\"widget_attachment\":[]}]");
        ExternalRecordMapping existing = mapping("data-1", 44L, JdyPullTaskWorker.sourceContentHash(page.get(0), "widget_attachment"));
        when(taskService.claimNextReady(eq("JIANDAOYUN"), eq("PULL_RESUME"), any(LocalDateTime.class)))
                .thenReturn(Optional.of(task));
        when(configService.getString("jdy.form.resume.entry-id", "")).thenReturn("entry-1");
        when(configService.getInt("jdy.pull.batch-size", 50)).thenReturn(50);
        when(client.listFormData("entry-1", 50, "")).thenReturn(page);
        when(mappings.findByTenantIdAndConnectorTypeAndObjectTypeAndExternalId(
                7L, "JIANDAOYUN", "RESUME", "data-1")).thenReturn(Optional.of(existing));
        when(resumes.findByIdAndTenantId(44L, 7L)).thenReturn(Optional.empty());
        when(processor.processResume("data-1", "entry-1", page.get(0))).thenReturn(92L);

        assertTrue(worker.runOnce());

        assertEquals(92L, existing.getLocalId());
        verify(processor).processResume("data-1", "entry-1", page.get(0));
        verify(mappings).save(existing);
    }

    @Test
    void skipsUnchangedMappedRecordWhenLocalResumeStillExists() throws Exception {
        IntegrationSyncTask task = runningTask(12L, 7L);
        JsonNode page = mapper.readTree("[{\"_id\":\"data-1\",\"widget_attachment\":[]}]");
        ExternalRecordMapping existing = mapping("data-1", 44L, JdyPullTaskWorker.sourceContentHash(page.get(0), "widget_attachment"));
        when(taskService.claimNextReady(eq("JIANDAOYUN"), eq("PULL_RESUME"), any(LocalDateTime.class)))
                .thenReturn(Optional.of(task));
        when(configService.getString("jdy.form.resume.entry-id", "")).thenReturn("entry-1");
        when(configService.getInt("jdy.pull.batch-size", 50)).thenReturn(50);
        when(client.listFormData("entry-1", 50, "")).thenReturn(page);
        when(mappings.findByTenantIdAndConnectorTypeAndObjectTypeAndExternalId(
                7L, "JIANDAOYUN", "RESUME", "data-1")).thenReturn(Optional.of(existing));
        when(resumes.findByIdAndTenantId(44L, 7L)).thenReturn(Optional.of(new Resume()));

        assertTrue(worker.runOnce());

        verify(processor, never()).processResume(anyString(), anyString(), any(JsonNode.class));
        verify(mappings, never()).save(any());
        verify(taskService).markSucceeded(12L);
    }

    @Test
    void scheduledPullResumesFromPersistedCursorAndAdvancesAfterPage() throws Exception {
        IntegrationSyncTask task = runningTask(15L, 7L);
        task.setTriggerType("SCHEDULED");
        JsonNode page = mapper.readTree("[{\"_id\":\"data-1\",\"widget_attachment\":[]}]");
        when(taskService.claimNextReady(eq("JIANDAOYUN"), eq("PULL_RESUME"), any(LocalDateTime.class)))
                .thenReturn(Optional.of(task));
        when(configService.getString("jdy.form.resume.entry-id", "")).thenReturn("entry-1");
        when(configService.getInt("jdy.pull.batch-size", 50)).thenReturn(50);
        when(cursorService.getCursor("JIANDAOYUN", "RESUME")).thenReturn("cursor-0");
        when(client.listFormData("entry-1", 50, "cursor-0")).thenReturn(page);
        when(mappings.findByTenantIdAndConnectorTypeAndObjectTypeAndExternalId(
                7L, "JIANDAOYUN", "RESUME", "data-1")).thenReturn(Optional.empty());
        when(processor.processResume("data-1", "entry-1", page.get(0))).thenReturn(93L);

        assertTrue(worker.runOnce());

        verify(cursorService).saveCursor(
                eq("JIANDAOYUN"), eq("RESUME"), eq("data-1"), any(LocalDateTime.class));
        verify(taskService).markSucceeded(15L);
    }

    @Test
    void skipsMappedRecordWhenOnlyAiWriteBackFieldsChanged() throws Exception {
        IntegrationSyncTask task = runningTask(14L, 7L);
        JsonNode page = mapper.readTree("[{\"_id\":\"data-1\",\"attachment-field\":[{\"name\":\"resume.pdf\",\"url\":\"https://files/1\"}],\"score-field\":95}]");
        ExternalRecordMapping existing = mapping(
                "data-1", 44L,
                JdyPullTaskWorker.sourceContentHash(page.get(0), "attachment-field"));
        when(taskService.claimNextReady(eq("JIANDAOYUN"), eq("PULL_RESUME"), any(LocalDateTime.class)))
                .thenReturn(Optional.of(task));
        when(configService.getString("jdy.form.resume.entry-id", "")).thenReturn("entry-1");
        when(configService.getString("jdy.form.resume.field-mapping", ""))
                .thenReturn("{\"widget_attachment\":\"attachment-field\",\"widget_ai_score\":\"score-field\"}");
        when(configService.getInt("jdy.pull.batch-size", 50)).thenReturn(50);
        when(client.listFormData("entry-1", 50, "")).thenReturn(page);
        when(mappings.findByTenantIdAndConnectorTypeAndObjectTypeAndExternalId(
                7L, "JIANDAOYUN", "RESUME", "data-1")).thenReturn(Optional.of(existing));
        when(resumes.findByIdAndTenantId(44L, 7L)).thenReturn(Optional.of(new Resume()));
        assertTrue(worker.runOnce());

        verify(processor, never()).processResume(anyString(), anyString(), any(JsonNode.class));
        verify(mappings, never()).save(any());
        verify(taskService).markSucceeded(14L);
    }

    @Test
    void remoteFailureMovesTaskToRetryWaitAndClearsTenant() throws Exception {
        IntegrationSyncTask task = runningTask(13L, 7L);
        when(taskService.claimNextReady(eq("JIANDAOYUN"), eq("PULL_RESUME"), any(LocalDateTime.class)))
                .thenReturn(Optional.of(task));
        when(configService.getString("jdy.form.resume.entry-id", "")).thenReturn("entry-1");
        when(configService.getInt("jdy.pull.batch-size", 50)).thenReturn(50);
        when(client.listFormData("entry-1", 50, "")).thenThrow(new IOException("remote down"));

        assertTrue(worker.runOnce());

        verify(taskService).markExecutionFailed(eq(13L), eq("JIANDAOYUN_PULL_FAILED"), eq("remote down"), any(LocalDateTime.class));
        verify(taskService, never()).markSucceeded(any());
        assertNull(TenantContext.getTenantId());
    }

    @Test
    void returnsFalseWhenNoTaskIsReady() {
        when(taskService.claimNextReady(eq("JIANDAOYUN"), eq("PULL_RESUME"), any(LocalDateTime.class)))
                .thenReturn(Optional.empty());

        assertFalse(worker.runOnce());
    }

    private IntegrationSyncTask runningTask(Long id, Long tenantId) {
        when(configService.getString("jdy.form.resume.field-mapping", ""))
                .thenReturn("{\"widget_attachment\":\"widget_attachment\"}");
        IntegrationSyncTask task = new IntegrationSyncTask();
        task.setId(id);
        task.setTenantId(tenantId);
        task.setConnectorType("JIANDAOYUN");
        task.setTaskType("PULL_RESUME");
        task.setTriggerType("MANUAL");
        task.setStatus("RUNNING");
        return task;
    }

    private ExternalRecordMapping mapping(String externalId, Long localId, String hash) {
        ExternalRecordMapping mapping = new ExternalRecordMapping();
        mapping.setTenantId(7L);
        mapping.setConnectorType("JIANDAOYUN");
        mapping.setObjectType("RESUME");
        mapping.setExternalId(externalId);
        mapping.setLocalType("RESUME");
        mapping.setLocalId(localId);
        mapping.setContentHash(hash);
        return mapping;
    }
}
