package com.hr.screener.integration;

import com.hr.screener.integration.model.IntegrationSyncTask;
import com.hr.screener.integration.repository.IntegrationSyncTaskRepository;
import com.hr.screener.integration.service.IntegrationTaskService;
import com.hr.screener.tenant.TenantContext;

import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import(IntegrationTaskService.class)
class IntegrationTaskServiceTest {

    @Autowired
    private IntegrationTaskService service;

    @Autowired
    private IntegrationSyncTaskRepository tasks;

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void duplicateActivePullReturnsExistingTask() {
        TenantContext.setTenantId(7L);

        IntegrationSyncTask first = service.create("JIANDAOYUN", "PULL_RESUME", "MANUAL");
        IntegrationSyncTask duplicate = service.create("JIANDAOYUN", "PULL_RESUME", "SCHEDULED");

        assertEquals(first.getId(), duplicate.getId());
        assertEquals(1, tasks.findByTenantIdOrderByCreatedAtDesc(7L).size());
    }

    @Test
    void manualPullIsQueuedSeparatelyWhenScheduledTaskIsActive() {
        TenantContext.setTenantId(7L);

        IntegrationSyncTask scheduled = service.create(
                "JIANDAOYUN", "PULL_RESUME", "SCHEDULED");
        IntegrationSyncTask manual = service.create(
                "JIANDAOYUN", "PULL_RESUME", "MANUAL");

        assertNotEquals(scheduled.getId(), manual.getId());
        assertEquals("MANUAL", manual.getTriggerType());
        assertEquals(2, tasks.findByTenantIdOrderByCreatedAtDesc(7L).size());
    }

    @Test
    void retryCreatesNewQueuedAttemptAfterDeadLetter() {
        TenantContext.setTenantId(7L);
        IntegrationSyncTask original = service.create("JIANDAOYUN", "PULL_RESUME", "MANUAL");
        service.markDeadLetter(original.getId(), "REMOTE_500", "upstream failed");

        IntegrationSyncTask retried = service.retry(original.getId(), "管理员修复配置后重试");

        assertNotEquals(original.getId(), retried.getId());
        assertEquals("QUEUED", retried.getStatus());
        assertEquals(original.getId(), retried.getRetryOfTaskId());
    }

    @Test
    void claimNextReadyTaskMovesItToRunningWithoutTenantContext() {
        TenantContext.setTenantId(7L);
        IntegrationSyncTask queued = service.create("JIANDAOYUN", "PULL_RESUME", "MANUAL");
        TenantContext.clear();

        IntegrationSyncTask claimed = service.claimNextReady(
                "JIANDAOYUN", "PULL_RESUME", LocalDateTime.now()).orElseThrow();

        assertEquals(queued.getId(), claimed.getId());
        assertEquals("RUNNING", claimed.getStatus());
        assertNotNull(claimed.getStartedAt());
        assertEquals(7L, claimed.getTenantId());
    }

    @Test
    void retryWaitTaskIsNotClaimedBeforeItsDueTime() {
        TenantContext.setTenantId(7L);
        IntegrationSyncTask queued = service.create("JIANDAOYUN", "PULL_RESUME", "MANUAL");
        IntegrationSyncTask running = service.claimNextReady(
                "JIANDAOYUN", "PULL_RESUME", LocalDateTime.now()).orElseThrow();
        TenantContext.setTenantId(7L);
        service.markRetryWait(running.getId(), "REMOTE_500", "upstream failed",
                LocalDateTime.now().plusMinutes(5));
        TenantContext.clear();

        assertTrue(service.claimNextReady(
                "JIANDAOYUN", "PULL_RESUME", LocalDateTime.now()).isEmpty());
        assertEquals("RETRY_WAIT", tasks.findById(queued.getId()).orElseThrow().getStatus());
    }

    @Test
    void thirdExecutionFailureMovesTaskToDeadLetter() {
        TenantContext.setTenantId(7L);
        IntegrationSyncTask task = service.create("JIANDAOYUN", "PULL_RESUME", "SCHEDULED");
        TenantContext.clear();

        for (int attempt = 1; attempt <= 3; attempt++) {
            IntegrationSyncTask running = service.claimNextReady(
                    "JIANDAOYUN", "PULL_RESUME", LocalDateTime.now().plusMinutes(10))
                    .orElseThrow();
            assertEquals(attempt, running.getAttemptCount());
            TenantContext.setTenantId(7L);
            task = service.markExecutionFailed(
                    running.getId(), "REMOTE_500", "upstream failed",
                    LocalDateTime.now().minusSeconds(1));
            TenantContext.clear();

            assertEquals(attempt < 3 ? "RETRY_WAIT" : "DEAD_LETTER", task.getStatus());
        }

        assertNotNull(task.getFinishedAt());
        assertEquals(3, task.getMaxAttempts());
    }

    @Test
    void successfulRunningTaskIsFinishedAtOneHundredPercent() {
        TenantContext.setTenantId(7L);
        service.create("JIANDAOYUN", "PULL_RESUME", "MANUAL");
        IntegrationSyncTask running = service.claimNextReady(
                "JIANDAOYUN", "PULL_RESUME", LocalDateTime.now()).orElseThrow();
        TenantContext.setTenantId(7L);

        IntegrationSyncTask succeeded = service.markSucceeded(running.getId());

        assertEquals("SUCCEEDED", succeeded.getStatus());
        assertEquals(100, succeeded.getProgress());
        assertNotNull(succeeded.getFinishedAt());
    }
}
