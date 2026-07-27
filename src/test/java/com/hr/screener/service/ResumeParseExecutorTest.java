package com.hr.screener.service;

import com.hr.screener.entity.Resume;
import com.hr.screener.repository.ResumeRepository;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.*;

class ResumeParseExecutorTest {

    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    @Test
    void parseAsyncRebuildsTenantContextFromResumeAndClearsItAfterwards() {
        ScreeningService screeningService = mock(ScreeningService.class);
        ResumeRepository resumeRepository = mock(ResumeRepository.class);
        Resume resume = new Resume();
        resume.setId(12L);
        resume.setTenantId(42L);
        when(resumeRepository.findByIdAndTenantId(12L, 42L)).thenReturn(Optional.of(resume));
        when(resumeRepository.findById(12L)).thenReturn(Optional.of(resume));
        doAnswer(invocation -> {
            assertEquals(42L, TenantContext.getTenantId());
            return null;
        }).when(screeningService).doParse(12L, "resume.pdf", "resume.pdf", "deepseek");

        ResumeParseExecutor executor = new ResumeParseExecutor(screeningService, resumeRepository);
        executor.parseAsync(12L, "resume.pdf", "resume.pdf", "deepseek");

        verify(screeningService).doParse(12L, "resume.pdf", "resume.pdf", "deepseek");
        assertNull(TenantContext.getTenantId());
    }
}
