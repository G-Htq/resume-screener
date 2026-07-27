package com.hr.screener.integration;

import com.hr.screener.integration.connector.ConnectionTestResult;
import com.hr.screener.integration.connector.dingtalk.DingTalkApiException;
import com.hr.screener.integration.connector.dingtalk.DingTalkConfig;
import com.hr.screener.integration.connector.dingtalk.DingTalkConnector;
import com.hr.screener.integration.connector.dingtalk.DingTalkOrgClient;
import com.hr.screener.integration.connector.dingtalk.DingTalkOrgDto;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DingTalkConnectorTest {

    @Test
    void reportsMissingCredentialsWithoutClaimingConnectionSuccess() {
        DingTalkConfig config = mock(DingTalkConfig.class);
        when(config.isConfigured()).thenReturn(false);
        DingTalkOrgClient orgClient = mock(DingTalkOrgClient.class);
        DingTalkConnector connector = new DingTalkConnector(config, orgClient);

        ConnectionTestResult result = connector.test();

        assertFalse(result.success());
        assertTrue(result.message().contains("配置"));
        verifyNoInteractions(orgClient);
    }

    @Test
    void succeedsWhenRemoteDepartmentsAreFetched() {
        DingTalkConfig config = mock(DingTalkConfig.class);
        when(config.isConfigured()).thenReturn(true);
        when(config.corpId()).thenReturn("ding1234");
        DingTalkOrgClient orgClient = mock(DingTalkOrgClient.class);
        when(orgClient.listAllDepartments()).thenReturn(List.of(
                new DingTalkOrgDto.Department(100L, "技术研发部", 1L,
                        null, 0, 0, 0, "技术研发部")));
        DingTalkConnector connector = new DingTalkConnector(config, orgClient);

        ConnectionTestResult result = connector.test();

        assertTrue(result.success());
        assertEquals(1, result.details().get("departmentCount"));
        assertEquals("ding1234", result.details().get("corpId"));
    }

    @Test
    void failsWithErrorCodeWhenApiThrows() {
        DingTalkConfig config = mock(DingTalkConfig.class);
        when(config.isConfigured()).thenReturn(true);
        DingTalkOrgClient orgClient = mock(DingTalkOrgClient.class);
        when(orgClient.listAllDepartments())
                .thenThrow(new DingTalkApiException("ERR_60011", "权限不足"));
        DingTalkConnector connector = new DingTalkConnector(config, orgClient);

        ConnectionTestResult result = connector.test();

        assertFalse(result.success());
        assertEquals("ERR_60011", result.details().get("errorCode"));
    }

    @Test
    void capabilitiesAdvertiseOrgAndEmployeeSync() {
        DingTalkConnector connector = new DingTalkConnector(
                mock(DingTalkConfig.class), mock(DingTalkOrgClient.class));
        assertTrue(connector.capabilities().contains("ORG_SYNC"));
        assertTrue(connector.capabilities().contains("EMPLOYEE_SYNC"));
        assertTrue(connector.capabilities().contains("RESIGNATION_CHECK"));
        assertFalse(connector.capabilities().contains("NOTIFICATION"),
                "尚未实现真实通知 API 时不能声明 NOTIFICATION 能力");
    }

    @Test
    void statusReportsConfiguredButNotRemoteVerified() {
        DingTalkConfig config = mock(DingTalkConfig.class);
        when(config.isConfigured()).thenReturn(true);
        when(config.corpId()).thenReturn("corp-x");
        when(config.agentId()).thenReturn("agent-y");
        when(config.orgSyncEnabled()).thenReturn(true);
        when(config.notificationEnabled()).thenReturn(false);
        when(config.callbackToken()).thenReturn("");
        when(config.callbackAesKey()).thenReturn("");
        DingTalkConnector connector = new DingTalkConnector(config, mock(DingTalkOrgClient.class));

        var status = connector.status();

        assertEquals(true, status.get("configured"));
        assertEquals("corp-x", status.get("corpId"));
        assertEquals(true, status.get("orgSyncEnabled"));
        // 不应主动调用 API
        assertEquals(false, status.get("remoteVerified"));
    }
}
