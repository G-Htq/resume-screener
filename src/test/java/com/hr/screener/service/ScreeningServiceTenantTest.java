package com.hr.screener.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hr.screener.entity.JobRequirement;
import com.hr.screener.entity.Resume;
import com.hr.screener.entity.ScreeningResult;
import com.hr.screener.llm.MultiLlmService;
import com.hr.screener.repository.JobRepository;
import com.hr.screener.repository.ResumeRepository;
import com.hr.screener.repository.ScreeningResultRepository;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class ScreeningServiceTenantTest {

    @TempDir
    Path uploadDir;

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void parallelScreeningPropagatesTenantAndPersistsTenantOwnedResults() throws Exception {
        ResumeParserService parser = mock(ResumeParserService.class);
        MultiLlmService llm = mock(MultiLlmService.class);
        ResumeRepository resumes = mock(ResumeRepository.class);
        JobRepository jobs = mock(JobRepository.class);
        ScreeningResultRepository results = mock(ScreeningResultRepository.class);
        KeywordMatchService keywordMatch = mock(KeywordMatchService.class);
        DeduplicationService deduplication = mock(DeduplicationService.class);
        IntentAnalysisService intentAnalysis = mock(IntentAnalysisService.class);
        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            Resume resume = new Resume();
            resume.setId(4L);
            resume.setTenantId(7L);
            resume.setCandidateName("Candidate");
            JobRequirement job = new JobRequirement();
            job.setId(9L);
            job.setTenantId(7L);
            job.setJobName("Java Engineer");
            job.setActive(true);

            when(jobs.findByTenantIdAndActiveTrue(7L)).thenReturn(List.of(job));
            when(resumes.findByIdAndTenantId(4L, 7L)).thenReturn(Optional.of(resume));
            when(jobs.findByIdAndTenantId(9L, 7L)).thenReturn(Optional.of(job));
            when(results.findByResumeIdAndJobIdAndTenantId(4L, 9L, 7L)).thenReturn(List.of());
            when(llm.chatForJson(anyString(), anyString())).thenReturn(
                    new ObjectMapper().readTree("{\"totalScore\":88,\"recommendation\":\"推荐\"}"));
            when(results.save(any(ScreeningResult.class))).thenAnswer(invocation -> invocation.getArgument(0));

            ScreeningService service = new ScreeningService(
                    parser, llm, resumes, jobs, results, keywordMatch, deduplication,
                    new JobTypeStrategyService(), intentAnalysis, executor);
            ReflectionTestUtils.setField(service, "screenConcurrency", 1);
            TenantContext.setTenantId(7L);

            List<ScreeningResult> saved = service.screenResumeAgainstAllJobs(4L, null);

            assertEquals(1, saved.size());
            assertEquals(7L, saved.get(0).getTenantId());
            verify(resumes).findByIdAndTenantId(4L, 7L);
            verify(jobs).findByIdAndTenantId(9L, 7L);
            verify(results).findByResumeIdAndJobIdAndTenantId(4L, 9L, 7L);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void parsingUsesTenantScopedActiveResumeLookup() {
        ResumeParserService parser = mock(ResumeParserService.class);
        MultiLlmService llm = mock(MultiLlmService.class);
        ResumeRepository resumes = mock(ResumeRepository.class);
        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            ScreeningService service = new ScreeningService(
                    parser, llm, resumes, mock(JobRepository.class),
                    mock(ScreeningResultRepository.class), mock(KeywordMatchService.class),
                    mock(DeduplicationService.class), new JobTypeStrategyService(),
                    mock(IntentAnalysisService.class), executor);
            TenantContext.setTenantId(7L);

            service.doParse(99L, "missing.pdf", "missing.pdf", null);

            verify(resumes).findByIdAndTenantId(99L, 7L);
            verify(resumes, never()).findById(99L);
            verifyNoInteractions(parser);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void externalResumeUploadCreatesTenantOwnedParsingRecord() throws Exception {
        ResumeRepository resumes = mock(ResumeRepository.class);
        when(resumes.save(any(Resume.class))).thenAnswer(invocation -> invocation.getArgument(0));
        ScreeningService service = createService(resumes);
        ReflectionTestUtils.setField(service, "uploadDir", uploadDir.toString());
        TenantContext.setTenantId(7L);

        Resume saved = service.uploadExternalResume(
                "candidate resume".getBytes(StandardCharsets.UTF_8), "candidate.txt", null);

        assertEquals(7L, saved.getTenantId());
        assertEquals("PARSING", saved.getStatus());
        assertEquals("candidate resume", Files.readString(Path.of(saved.getFilePath())));
    }

    @Test
    void externalResumeUploadWithoutTenantDoesNotLeaveOrphanFile() throws Exception {
        ScreeningService service = createService(mock(ResumeRepository.class));
        ReflectionTestUtils.setField(service, "uploadDir", uploadDir.toString());

        assertThrows(RuntimeException.class, () -> service.uploadExternalResume(
                "candidate resume".getBytes(StandardCharsets.UTF_8), "candidate.txt", null));
        try (var files = Files.list(uploadDir)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void externalResumeUploadDeletesFileWhenDatabaseSaveFails() throws Exception {
        ResumeRepository resumes = mock(ResumeRepository.class);
        when(resumes.save(any(Resume.class))).thenThrow(new RuntimeException("database unavailable"));
        ScreeningService service = createService(resumes);
        ReflectionTestUtils.setField(service, "uploadDir", uploadDir.toString());
        TenantContext.setTenantId(7L);

        assertThrows(RuntimeException.class, () -> service.uploadExternalResume(
                "candidate resume".getBytes(StandardCharsets.UTF_8), "candidate.txt", null));
        try (var files = Files.list(uploadDir)) {
            assertEquals(0, files.count());
        }
    }

    private ScreeningService createService(ResumeRepository resumes) {
        return new ScreeningService(
                mock(ResumeParserService.class), mock(MultiLlmService.class), resumes,
                mock(JobRepository.class), mock(ScreeningResultRepository.class),
                mock(KeywordMatchService.class), mock(DeduplicationService.class),
                new JobTypeStrategyService(), mock(IntentAnalysisService.class), Runnable::run);
    }
}
