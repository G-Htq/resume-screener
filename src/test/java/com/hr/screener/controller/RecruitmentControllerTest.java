package com.hr.screener.controller;

import com.hr.screener.entity.ManpowerPlan;
import com.hr.screener.repository.*;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RecruitmentControllerTest {
    private ManpowerPlanRepository manpowerPlanRepository;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        DepartmentRepository departmentRepository = mock(DepartmentRepository.class);
        manpowerPlanRepository = mock(ManpowerPlanRepository.class);
        RecruitmentPlanRepository recruitmentPlanRepository = mock(RecruitmentPlanRepository.class);
        InterviewRepository interviewRepository = mock(InterviewRepository.class);
        OfferRepository offerRepository = mock(OfferRepository.class);
        ScreeningResultRepository screeningResultRepository = mock(ScreeningResultRepository.class);
        ResumeRepository resumeRepository = mock(ResumeRepository.class);
        JobRepository jobRepository = mock(JobRepository.class);
        RecruitmentController controller = new RecruitmentController(
                departmentRepository, manpowerPlanRepository, recruitmentPlanRepository,
                interviewRepository, offerRepository, screeningResultRepository,
                resumeRepository, jobRepository);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        TenantContext.setTenantId(1L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void updateManpowerPlanEditsExistingRecordInsteadOfCreatingDuplicate() throws Exception {
        ManpowerPlan plan = new ManpowerPlan();
        plan.setId(7L);
        plan.setTenantId(1L);
        plan.setHeadcount(3);
        plan.setCurrentCount(1);
        when(manpowerPlanRepository.findByIdAndTenantId(7L, 1L)).thenReturn(Optional.of(plan));
        when(manpowerPlanRepository.save(any(ManpowerPlan.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(put("/api/recruitment/manpower-plans/7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionName\":\"Java工程师\",\"headcount\":5,\"currentCount\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.gapCount").value(3));

        verify(manpowerPlanRepository).save(plan);
    }

    @Test
    void approveManpowerPlanDoesNotAllowCrossTenantId() throws Exception {
        ManpowerPlan foreignPlan = new ManpowerPlan();
        foreignPlan.setId(8L);
        foreignPlan.setTenantId(2L);
        when(manpowerPlanRepository.findByIdAndTenantId(8L, 1L)).thenReturn(Optional.empty());

        mockMvc.perform(put("/api/recruitment/manpower-plans/8/approve"))
                .andExpect(status().isNotFound());

        verify(manpowerPlanRepository, never()).save(any());
    }
}
