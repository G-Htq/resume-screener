package com.hr.screener.mail;

import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EmailImportTaskExecutorTest {

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void submitsBackgroundImportOncePerTenantAndRestoresTenantContext() {
        EmailImportService service = mock(EmailImportService.class);
        EmailImportService.ImportSummary summary = new EmailImportService.ImportSummary();
        summary.success = true;
        when(service.importNow("deepseek")).thenReturn(summary);
        Executor sameThread = Runnable::run;
        EmailImportTaskExecutor executor = new EmailImportTaskExecutor(service, sameThread);

        assertTrue(executor.submit(7L, "deepseek"));
        verify(service).importNow("deepseek");
        assertNull(TenantContext.getTenantId());
        assertFalse(executor.isRunning(7L));
    }
}
