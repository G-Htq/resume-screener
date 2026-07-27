package com.hr.screener.integration;

import com.hr.screener.config.ConfigRepository;
import com.hr.screener.config.ConfigService;
import com.hr.screener.integration.model.IntegrationSchedule;
import com.hr.screener.integration.repository.IntegrationScheduleRepository;
import com.hr.screener.integration.service.IntegrationScheduleService;
import com.hr.screener.integration.service.IntegrationTaskService;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IntegrationScheduleServiceTest {

    @Mock private IntegrationScheduleRepository schedules;
    @Mock private ConfigRepository configRepository;
    @Mock private ConfigService configService;
    @Mock private IntegrationTaskService taskService;

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void syncCurrentTenantCreatesEnabledJdyPullScheduleFromConfig() {
        TenantContext.setTenantId(7L);
        when(configService.getBoolean("jdy.pull.enabled", false)).thenReturn(true);
        when(configService.getInt("jdy.pull.interval-seconds", 300)).thenReturn(120);
        when(configService.getInt("jdy.pull.batch-size", 50)).thenReturn(80);
        when(schedules.findByTenantIdAndConnectorTypeAndTaskType(
                7L, "JIANDAOYUN", "PULL_RESUME")).thenReturn(Optional.empty());
        when(schedules.save(any(IntegrationSchedule.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        IntegrationScheduleService service = service();

        IntegrationSchedule saved = service.syncCurrentTenantJdyPull();

        assertTrue(saved.isEnabled());
        assertEquals(120, saved.getIntervalSeconds());
        assertEquals(80, saved.getBatchSize());
        assertEquals(0, saved.getOverlapSeconds());
        assertNotNull(saved.getNextRunAt());
        verify(configService, never()).getInt("jdy.pull.overlap-seconds", 600);
        verify(schedules).save(saved);
    }

    @Test
    void dispatchDueScheduleCreatesTenantTaskAndAdvancesNextRun() {
        IntegrationSchedule due = new IntegrationSchedule();
        due.setId(3L);
        due.setTenantId(7L);
        due.setConnectorType("JIANDAOYUN");
        due.setTaskType("PULL_RESUME");
        due.setEnabled(true);
        due.setIntervalSeconds(120);
        due.setBatchSize(50);
        due.setNextRunAt(LocalDateTime.now().minusSeconds(1));
        when(schedules.findDue(any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(due));
        when(taskService.create("JIANDAOYUN", "PULL_RESUME", "SCHEDULED"))
                .thenAnswer(invocation -> {
                    assertEquals(7L, TenantContext.getTenantId());
                    return null;
                });
        IntegrationScheduleService service = service();

        assertTrue(service.dispatchNextDue());

        ArgumentCaptor<IntegrationSchedule> saved = ArgumentCaptor.forClass(IntegrationSchedule.class);
        verify(schedules).save(saved.capture());
        assertTrue(saved.getValue().getNextRunAt().isAfter(LocalDateTime.now().plusSeconds(100)));
        assertEquals(null, TenantContext.getTenantId());
    }

    private IntegrationScheduleService service() {
        return new IntegrationScheduleService(schedules, configRepository, configService, taskService);
    }
}
