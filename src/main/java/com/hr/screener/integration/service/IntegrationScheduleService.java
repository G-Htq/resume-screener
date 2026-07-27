package com.hr.screener.integration.service;

import com.hr.screener.config.ConfigEntity;
import com.hr.screener.config.ConfigRepository;
import com.hr.screener.config.ConfigService;
import com.hr.screener.integration.model.IntegrationSchedule;
import com.hr.screener.integration.repository.IntegrationScheduleRepository;
import com.hr.screener.tenant.TenantContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class IntegrationScheduleService {

    private static final String CONNECTOR = "JIANDAOYUN";
    private static final String TASK_TYPE = "PULL_RESUME";

    private final IntegrationScheduleRepository schedules;
    private final ConfigRepository configRepository;
    private final ConfigService configService;
    private final IntegrationTaskService taskService;

    public IntegrationScheduleService(IntegrationScheduleRepository schedules,
                                      ConfigRepository configRepository,
                                      ConfigService configService,
                                      IntegrationTaskService taskService) {
        this.schedules = schedules;
        this.configRepository = configRepository;
        this.configService = configService;
        this.taskService = taskService;
    }

    @Transactional
    public IntegrationSchedule syncCurrentTenantJdyPull() {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) throw new IllegalStateException("缺少租户上下文");

        IntegrationSchedule schedule = schedules
                .findByTenantIdAndConnectorTypeAndTaskType(tenantId, CONNECTOR, TASK_TYPE)
                .orElseGet(IntegrationSchedule::new);
        boolean enabled = configService.getBoolean("jdy.pull.enabled", false);
        int intervalSeconds = Math.max(30,
                configService.getInt("jdy.pull.interval-seconds", 300));
        int batchSize = Math.max(1, Math.min(100,
                configService.getInt("jdy.pull.batch-size", 50)));

        schedule.setConnectorType(CONNECTOR);
        schedule.setTaskType(TASK_TYPE);
        schedule.setEnabled(enabled);
        schedule.setIntervalSeconds(intervalSeconds);
        schedule.setBatchSize(batchSize);
        schedule.setOverlapSeconds(0);
        if (enabled && schedule.getNextRunAt() == null) {
            schedule.setNextRunAt(LocalDateTime.now());
        } else if (!enabled) {
            schedule.setNextRunAt(null);
            schedule.setLockedBy(null);
            schedule.setLockedUntil(null);
        }
        return schedules.save(schedule);
    }

    /**
     * 将显式配置与持久化调度表对齐，服务重启后也能恢复定时拉取。
     */
    @Transactional
    public int reconcileJdySchedules() {
        Set<Long> tenantIds = new HashSet<>();
        for (ConfigEntity config : configRepository
                .findByConfigKeyAndConfigValueIgnoreCase("jdy.pull.enabled", "true")) {
            if (config.getTenantId() != null) tenantIds.add(config.getTenantId());
        }
        for (IntegrationSchedule schedule : schedules.findByConnectorTypeAndTaskType(CONNECTOR, TASK_TYPE)) {
            if (schedule.getTenantId() != null) tenantIds.add(schedule.getTenantId());
        }

        Long previousTenant = TenantContext.getTenantId();
        try {
            for (Long tenantId : tenantIds) {
                TenantContext.setTenantId(tenantId);
                syncCurrentTenantJdyPull();
            }
        } finally {
            if (previousTenant == null) TenantContext.clear();
            else TenantContext.setTenantId(previousTenant);
        }
        return tenantIds.size();
    }

    @Transactional
    public boolean dispatchNextDue() {
        LocalDateTime now = LocalDateTime.now();
        List<IntegrationSchedule> due = schedules.findDue(now, PageRequest.of(0, 1));
        if (due.isEmpty()) return false;

        IntegrationSchedule schedule = due.get(0);
        Long previousTenant = TenantContext.getTenantId();
        try {
            TenantContext.setTenantId(schedule.getTenantId());
            taskService.create(schedule.getConnectorType(), schedule.getTaskType(), "SCHEDULED");
            schedule.setNextRunAt(now.plusSeconds(schedule.getIntervalSeconds()));
            schedule.setLockedBy(null);
            schedule.setLockedUntil(null);
            schedules.save(schedule);
            return true;
        } finally {
            if (previousTenant == null) TenantContext.clear();
            else TenantContext.setTenantId(previousTenant);
        }
    }
}
