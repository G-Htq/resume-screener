package com.hr.screener.integration;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.annotation.SaMode;
import com.hr.screener.config.ConfigController;
import com.hr.screener.integration.api.ConnectorController;
import com.hr.screener.integration.api.IntegrationTaskController;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class IntegrationAuthorizationTest {

    private static final Set<String> MANAGER_OR_ADMIN =
            Set.of("HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN");
    private static final Set<String> TENANT_ADMIN_ONLY =
            Set.of("TENANT_ADMIN", "SUPER_ADMIN");

    @Test
    void readEndpointsRequireManagerOrAdmin() throws Exception {
        assertRoles(ConnectorController.class.getMethod("list"), MANAGER_OR_ADMIN);
        assertRoles(ConnectorController.class.getMethod("status", String.class), MANAGER_OR_ADMIN);
        assertRoles(IntegrationTaskController.class.getMethod("list"), MANAGER_OR_ADMIN);
        assertRoles(IntegrationTaskController.class.getMethod("get", Long.class), MANAGER_OR_ADMIN);
    }

    @Test
    void mutationAndRemoteProbeEndpointsRequireTenantAdmin() throws Exception {
        assertRoles(ConfigController.class.getMethod("getConfigs"), TENANT_ADMIN_ONLY);
        assertRoles(ConfigController.class.getMethod("getConfig", String.class), TENANT_ADMIN_ONLY);
        assertRoles(ConfigController.class.getMethod("updateConfig", String.class, Map.class), TENANT_ADMIN_ONLY);
        assertRoles(ConfigController.class.getMethod("testLlm", String.class), TENANT_ADMIN_ONLY);
        assertRoles(ConfigController.class.getMethod("testJdy"), TENANT_ADMIN_ONLY);
        assertRoles(ConnectorController.class.getMethod("test", String.class), TENANT_ADMIN_ONLY);
        assertRoles(ConnectorController.class.getMethod("sync", String.class, Map.class), TENANT_ADMIN_ONLY);
        assertRoles(IntegrationTaskController.class.getMethod("retry", Long.class, Map.class), TENANT_ADMIN_ONLY);
    }

    private void assertRoles(Method method, Set<String> expected) {
        SaCheckRole annotation = method.getAnnotation(SaCheckRole.class);
        assertNotNull(annotation, () -> method + " 缺少角色权限控制");
        assertEquals(SaMode.OR, annotation.mode());
        assertEquals(expected, Set.copyOf(Arrays.asList(annotation.value())));
    }
}
