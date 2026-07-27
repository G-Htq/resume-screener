package com.hr.screener.integration.worker;

import com.hr.screener.integration.service.IntegrationScheduleService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class JdyPullScheduleDispatcher {

    private static final int MAX_DISPATCH_PER_TICK = 100;

    private final IntegrationScheduleService schedules;

    public JdyPullScheduleDispatcher(IntegrationScheduleService schedules) {
        this.schedules = schedules;
    }

    @Scheduled(fixedDelayString = "${app.integration-schedule-interval:10000}")
    public void dispatch() {
        try {
            schedules.reconcileJdySchedules();
            for (int i = 0; i < MAX_DISPATCH_PER_TICK; i++) {
                if (!schedules.dispatchNextDue()) break;
            }
        } catch (Exception e) {
            log.error("简道云定时拉取调度失败", e);
        }
    }
}
