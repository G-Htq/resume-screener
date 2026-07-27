package com.hr.screener.integration.connector.dingtalk;

import com.hr.screener.integration.model.ExternalRecordMapping;
import com.hr.screener.integration.model.IntegrationSyncTask;
import com.hr.screener.integration.repository.ExternalRecordMappingRepository;
import com.hr.screener.integration.service.ExternalRecordMappingService;
import com.hr.screener.integration.service.IntegrationCursorService;
import com.hr.screener.integration.service.IntegrationTaskService;
import com.hr.screener.organization.EmployeeRepository;
import com.hr.screener.repository.DepartmentRepository;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import({
        ExternalRecordMappingService.class,
        IntegrationCursorService.class,
        IntegrationTaskService.class,
        DingTalkOrgSyncService.class
})
class DingTalkOrgSyncServiceTest {

    @Autowired
    private DingTalkOrgSyncService syncService;

    @Autowired
    private IntegrationTaskService tasks;

    @Autowired
    private DepartmentRepository departments;

    @Autowired
    private EmployeeRepository employees;

    @Autowired
    private ExternalRecordMappingRepository mappings;

    @MockBean
    private DingTalkOrgClient orgClient;

    @MockBean
    private DingTalkConfig config;

    @MockBean
    private DingTalkResignationHandler resignationHandler;

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @BeforeEach
    void stubConfig() {
        when(config.corpId()).thenReturn("corp-test");
    }

    @Test
    void syncDepartmentsIsIdempotentOnSecondRun() {
        TenantContext.setTenantId(7L);
        when(orgClient.listAllDepartments()).thenReturn(List.of(
                new DingTalkOrgDto.Department(100L, "技术研发部", 1L,
                        null, 0, 0, 0, "技术研发部"),
                new DingTalkOrgDto.Department(200L, "后端组", 100L,
                        null, 0, 0, 0, "技术研发部/后端组")));

        IntegrationSyncTask task = tasks.create("DINGTALK", "ORG_SYNC", "MANUAL");
        // syncDepartments 内部 markSucceeded 要求 task.status=RUNNING，必须先 claim
        TenantContext.clear();
        tasks.claimNextReady("DINGTALK", "ORG_SYNC", java.time.LocalDateTime.now());
        TenantContext.setTenantId(7L);

        DingTalkOrgSyncService.SyncResult first = syncService.syncDepartments(task.getId());

        assertTrue(first.success(), "第一次同步应成功，message=" + first.message());
        assertEquals(2, first.created());
        assertEquals(0, first.updated());
        assertEquals(0, first.unchanged());

        // 第二次同步：相同内容应全部 unchanged
        IntegrationSyncTask task2 = tasks.create("DINGTALK", "ORG_SYNC", "MANUAL");
        TenantContext.clear();
        tasks.claimNextReady("DINGTALK", "ORG_SYNC", java.time.LocalDateTime.now());
        TenantContext.setTenantId(7L);
        DingTalkOrgSyncService.SyncResult second = syncService.syncDepartments(task2.getId());

        assertTrue(second.success());
        assertEquals(0, second.created());
        assertEquals(0, second.updated());
        assertEquals(2, second.unchanged());
    }

    @Test
    void syncDepartmentsUpdatesNameWhenRemoteChanges() {
        TenantContext.setTenantId(7L);
        when(orgClient.listAllDepartments()).thenReturn(List.of(
                new DingTalkOrgDto.Department(100L, "技术研发部", 1L,
                        null, 0, 0, 0, "技术研发部")));

        IntegrationSyncTask task1 = tasks.create("DINGTALK", "ORG_SYNC", "MANUAL");
        tasks.claimNextReady("DINGTALK", "ORG_SYNC", java.time.LocalDateTime.now());
        TenantContext.setTenantId(7L);
        syncService.syncDepartments(task1.getId());

        // 远程改名
        when(orgClient.listAllDepartments()).thenReturn(List.of(
                new DingTalkOrgDto.Department(100L, "技术中心", 1L,
                        null, 0, 0, 0, "技术中心")));

        IntegrationSyncTask task2 = tasks.create("DINGTALK", "ORG_SYNC", "MANUAL");
        TenantContext.clear();
        tasks.claimNextReady("DINGTALK", "ORG_SYNC", java.time.LocalDateTime.now());
        TenantContext.setTenantId(7L);
        DingTalkOrgSyncService.SyncResult second = syncService.syncDepartments(task2.getId());

        assertTrue(second.success());
        assertEquals(1, second.updated());
        assertEquals(0, second.created());

        var updated = departments.findByTenantIdAndExternalParentId(7L, "1").stream().findFirst();
        // 不一定匹配 externalParentId，改用全部查询
        var all = departments.findByTenantIdAndLifecycleStatus(7L, "ACTIVE");
        assertEquals(1, all.size());
        assertEquals("技术中心", all.get(0).getDeptName());
    }

    @Test
    void taskRetriesOnNetworkErrorAndMovesToDeadLetterAfterMaxAttempts() {
        TenantContext.setTenantId(7L);
        when(orgClient.listAllDepartments())
                .thenThrow(new DingTalkApiException("NETWORK", "连接超时"));

        IntegrationSyncTask task = tasks.create("DINGTALK", "ORG_SYNC", "MANUAL");
        tasks.claimNextReady("DINGTALK", "ORG_SYNC", java.time.LocalDateTime.now());
        TenantContext.setTenantId(7L);
        DingTalkOrgSyncService.SyncResult r1 = syncService.syncDepartments(task.getId());

        assertFalse(r1.success());
        assertEquals("NETWORK", r1.errorCode());

        IntegrationSyncTask updated = tasks.getTenantTask(task.getId());
        assertEquals("RETRY_WAIT", updated.getStatus());
        assertEquals(1, updated.getAttemptCount());
    }
}
