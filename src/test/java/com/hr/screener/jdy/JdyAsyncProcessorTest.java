package com.hr.screener.jdy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hr.screener.config.ConfigService;
import com.hr.screener.entity.Resume;
import com.hr.screener.entity.ScreeningResult;
import com.hr.screener.repository.ResumeRepository;
import com.hr.screener.service.ScreeningService;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JdyAsyncProcessorTest {

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void downloadsParsesScreensAndWritesBackUsingConfiguredFieldIds() throws Exception {
        ConfigService config = mock(ConfigService.class);
        JdyApiClient client = mock(JdyApiClient.class);
        ScreeningService screening = mock(ScreeningService.class);
        ResumeRepository resumes = mock(ResumeRepository.class);
        when(config.getString("jdy.form.resume.field-mapping", ""))
                .thenReturn("{\"widget_attachment\":\"attachment-field\"," +
                        "\"widget_ai_score\":\"score-field\"," +
                        "\"widget_recommendation\":\"recommendation-field\"," +
                        "\"widget_analysis_report\":\"report-field\"}");
        when(config.getString("jdy.form.resume.entry-id", "")).thenReturn("entry-1");
        byte[] content = "candidate resume".getBytes(StandardCharsets.UTF_8);
        when(client.downloadAttachment("entry-1", "data-1", "attachment-field",
                new ObjectMapper().createObjectNode()))
                .thenReturn(new JdyApiClient.DownloadedAttachment("candidate.txt", content));
        Resume created = new Resume();
        created.setId(12L);
        created.setTenantId(7L);
        created.setFileName("candidate.txt");
        created.setFilePath("uploads/candidate.txt");
        when(screening.uploadExternalResume(content, "candidate.txt", null)).thenReturn(created);

        Resume parsed = new Resume();
        parsed.setId(12L);
        parsed.setTenantId(7L);
        parsed.setStatus("PARSED");
        parsed.setDedupStatus("NEW");
        when(resumes.findByIdAndTenantId(12L, 7L)).thenReturn(Optional.of(parsed));

        ScreeningResult result = new ScreeningResult();
        result.setTotalScore(91);
        result.setRecommendation("强烈推荐");
        result.setSummary("高度匹配");
        when(screening.screenResumeAgainstAllJobs(12L, null)).thenReturn(List.of(result));
        TenantContext.setTenantId(7L);

        JdyAsyncProcessor processor = new JdyAsyncProcessor(config, client, screening, resumes);
        var formData = new ObjectMapper().createObjectNode();
        Long resumeId = processor.processResume("data-1", "entry-1", formData);

        org.junit.jupiter.api.Assertions.assertEquals(12L, resumeId);
        verify(screening).doParse(12L, "uploads/candidate.txt", "candidate.txt", null);
        verify(screening).screenResumeAgainstAllJobs(12L, null);
        verify(client).updateFormData(eq("entry-1"), eq("data-1"), eq(Map.of(
                "score-field", 91,
                "recommendation-field", "强烈推荐",
                "report-field", "高度匹配")));
    }
}
