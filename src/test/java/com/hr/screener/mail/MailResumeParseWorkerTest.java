package com.hr.screener.mail;

import com.hr.screener.entity.EmailImportLog;
import com.hr.screener.entity.Resume;
import com.hr.screener.repository.EmailImportLogRepository;
import com.hr.screener.repository.ResumeRepository;
import com.hr.screener.service.ScreeningService;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MailResumeParseWorkerTest {

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void processesOneDurableQueueEntryAndClearsTenantContext() {
        EmailImportLogRepository jobs = mock(EmailImportLogRepository.class);
        ResumeRepository resumes = mock(ResumeRepository.class);
        ScreeningService screening = mock(ScreeningService.class);

        EmailImportLog job = new EmailImportLog();
        job.setId(9L);
        job.setTenantId(7L);
        job.setResumeId(42L);
        job.setAttachmentName("张三简历.pdf");
        job.setImportStatus("QUEUED");
        job.setProvider("deepseek");
        job.setAutoScreen(false);
        job.setNextAttemptAt(LocalDateTime.now().minusSeconds(1));

        Resume resume = new Resume();
        resume.setId(42L);
        resume.setTenantId(7L);
        resume.setFileName("张三简历.pdf");
        resume.setFilePath("/uploads/42.pdf");
        resume.setStatus("QUEUED");

        when(jobs.findNextReady(any(), any())).thenReturn(Optional.of(job));
        when(resumes.findByIdAndTenantId(42L, 7L)).thenReturn(Optional.of(resume));
        when(jobs.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(jobs.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(resumes.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        doAnswer(invocation -> {
            assertEquals(7L, TenantContext.getTenantId());
            resume.setStatus("PARSED");
            return null;
        }).when(screening).doParse(42L, "/uploads/42.pdf", "张三简历.pdf", "deepseek");

        MailResumeParseWorker worker = new MailResumeParseWorker(jobs, resumes, screening, 3);
        boolean processed = worker.processNext();

        assertEquals(true, processed);
        assertEquals("COMPLETED", job.getImportStatus());
        assertEquals(1, job.getParseAttempts());
        assertEquals("PARSED", resume.getStatus());
        assertNull(TenantContext.getTenantId());
    }
}
