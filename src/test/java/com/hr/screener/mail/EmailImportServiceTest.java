package com.hr.screener.mail;

import com.hr.screener.config.ConfigService;
import com.hr.screener.entity.EmailImportLog;
import com.hr.screener.entity.LifecycleStatus;
import com.hr.screener.entity.Resume;
import com.hr.screener.repository.EmailImportLogRepository;
import com.hr.screener.repository.ResumeRepository;
import com.hr.screener.repository.SysTenantRepository;
import com.hr.screener.service.ResumeParserService;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EmailImportServiceTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void reprocessCompletedLogRestoresSoftDeletedResumeBeforeQueueing() throws Exception {
        ResumeRepository resumes = mock(ResumeRepository.class);
        EmailImportLogRepository logs = mock(EmailImportLogRepository.class);
        Path retainedFile = Files.writeString(tempDir.resolve("resume.txt"), "resume");

        Resume deleted = new Resume();
        deleted.setId(42L);
        deleted.setTenantId(7L);
        deleted.setFileName("resume.txt");
        deleted.setFilePath(retainedFile.toString());
        deleted.setStatus("PARSED");
        deleted.setLifecycleStatus(LifecycleStatus.DELETED);
        deleted.setDeletedAt(LocalDateTime.now().minusHours(1));
        deleted.setDeletedBy(99L);
        deleted.setDeleteReason("误删");

        EmailImportLog log = new EmailImportLog();
        log.setId(9L);
        log.setTenantId(7L);
        log.setResumeId(42L);
        log.setAttachmentName("resume.txt");
        log.setFilePath(retainedFile.toString());
        log.setImportStatus("COMPLETED");

        when(logs.findByIdAndTenantIdForUpdate(9L, 7L)).thenReturn(Optional.of(log));
        when(resumes.findByIdAndTenantId(42L, 7L)).thenReturn(Optional.empty());
        when(resumes.findByIdAndTenantIdIncludingDeleted(42L, 7L)).thenReturn(Optional.of(deleted));
        when(resumes.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(logs.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        EmailImportService service = new EmailImportService(
                mock(ConfigService.class), resumes, logs, mock(SysTenantRepository.class),
                mock(ResumeParserService.class), mock(ResumeAttachmentClassifier.class));
        TenantContext.setTenantId(7L);

        Map<String, Object> result = service.reprocessLog(9L);

        assertTrue((Boolean) result.get("success"));
        assertEquals(LifecycleStatus.ACTIVE, deleted.getLifecycleStatus());
        assertEquals("QUEUED", deleted.getStatus());
        assertNull(deleted.getDeletedAt());
        assertNull(deleted.getDeletedBy());
        assertNull(deleted.getDeleteReason());
    }
}
