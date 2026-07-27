package com.hr.screener.config;

import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AsyncConfigTest {

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void propagatesTenantToAsyncTaskAndDoesNotLeakItToNextTask() throws Exception {
        ThreadPoolTaskExecutor executor = (ThreadPoolTaskExecutor) new AsyncConfig().asyncExecutor();
        try {
            AtomicReference<Long> firstTenant = new AtomicReference<>();
            CountDownLatch firstDone = new CountDownLatch(1);
            TenantContext.setTenantId(7L);
            executor.execute(() -> {
                firstTenant.set(TenantContext.getTenantId());
                firstDone.countDown();
            });
            assertTrue(firstDone.await(5, TimeUnit.SECONDS));
            assertEquals(7L, firstTenant.get());

            TenantContext.clear();
            AtomicReference<Long> secondTenant = new AtomicReference<>(-1L);
            CountDownLatch secondDone = new CountDownLatch(1);
            executor.execute(() -> {
                secondTenant.set(TenantContext.getTenantId());
                secondDone.countDown();
            });
            assertTrue(secondDone.await(5, TimeUnit.SECONDS));
            assertNull(secondTenant.get());
        } finally {
            executor.shutdown();
        }
    }
}
