package com.hr.screener.metadata;

import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 字段权限服务测试。
 *
 * <p>覆盖：
 * <ul>
 *   <li>权限规则 CRUD（幂等性、角色/范围/脱敏校验）</li>
 *   <li>RBAC：基于角色码的权限决策</li>
 *   <li>ABAC：基于数据范围的匹配（SELF ⊂ DEPT ⊂ DEPT_AND_SUB ⊂ ALL）</li>
 *   <li>多规则匹配取最高优先级</li>
 *   <li>无规则时走默认决策</li>
 *   <li>脱敏策略实现（PHONE/EMAIL/ID_CARD/FULL）</li>
 *   <li>跨租户隔离</li>
 * </ul>
 */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import({FieldPermissionService.class, FieldDefinitionService.class,
        FieldValueService.class, FieldMappingService.class})
class FieldPermissionServiceTest {

    @Autowired
    private FieldPermissionService permissionService;

    @Autowired
    private FieldDefinitionService definitionService;

    @Autowired
    private FieldPermissionRepository permissions;

    private Long fieldId;

    @BeforeEach
    void setup() {
        TenantContext.setTenantId(7L);
        fieldId = definitionService.createDefinition(
                new FieldDefinitionService.CreateDefinitionCommand(
                        "CANDIDATE", "test_field", "STRING", false, null, 1L)).getId();
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void grantPermissionSucceeds() {
        FieldPermission p = permissionService.grantPermission(
                new FieldPermissionService.GrantPermissionCommand(
                        fieldId, "HR_VIEWER", "ALL",
                        true, false, "MASK_FULL", 0, 1L));

        assertNotNull(p.getId());
        assertEquals("HR_VIEWER", p.getRoleCode());
        assertEquals("ALL", p.getDataScope());
        assertEquals("MASK_FULL", p.getMaskStrategy());
    }

    @Test
    void grantPermissionRejectsDuplicate() {
        permissionService.grantPermission(new FieldPermissionService.GrantPermissionCommand(
                fieldId, "HR_VIEWER", "ALL", true, false, "NONE", 0, 1L));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                permissionService.grantPermission(new FieldPermissionService.GrantPermissionCommand(
                        fieldId, "HR_VIEWER", "ALL", true, false, "NONE", 0, 1L)));
        assertTrue(ex.getMessage().contains("权限规则已存在"));
    }

    @Test
    void grantPermissionRejectsInvalidRoleCode() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                permissionService.grantPermission(new FieldPermissionService.GrantPermissionCommand(
                        fieldId, "INVALID_ROLE", "ALL", true, false, "NONE", 0, 1L)));
        assertTrue(ex.getMessage().contains("不支持的角色码"));
    }

    @Test
    void grantPermissionRejectsInvalidDataScope() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                permissionService.grantPermission(new FieldPermissionService.GrantPermissionCommand(
                        fieldId, "HR_VIEWER", "INVALID_SCOPE", true, false, "NONE", 0, 1L)));
        assertTrue(ex.getMessage().contains("不支持的数据范围"));
    }

    @Test
    void grantPermissionRejectsInvalidMaskStrategy() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                permissionService.grantPermission(new FieldPermissionService.GrantPermissionCommand(
                        fieldId, "HR_VIEWER", "ALL", true, false, "INVALID_MASK", 0, 1L)));
        assertTrue(ex.getMessage().contains("不支持的脱敏策略"));
    }

    @Test
    void updatePermissionChangesFields() {
        FieldPermission p = permissionService.grantPermission(
                new FieldPermissionService.GrantPermissionCommand(
                        fieldId, "HR_VIEWER", "ALL",
                        true, false, "NONE", 0, 1L));

        FieldPermission updated = permissionService.updatePermission(p.getId(),
                new FieldPermissionService.UpdatePermissionCommand(
                        false, true, "MASK_FULL", 10, 1L));

        assertFalse(updated.getCanView());
        assertTrue(updated.getCanEdit());
        assertEquals("MASK_FULL", updated.getMaskStrategy());
        assertEquals(10, updated.getPriority());
    }

    @Test
    void revokePermissionRemovesRule() {
        FieldPermission p = permissionService.grantPermission(
                new FieldPermissionService.GrantPermissionCommand(
                        fieldId, "HR_VIEWER", "ALL", true, false, "NONE", 0, 1L));

        permissionService.revokePermission(p.getId(), 1L);

        assertTrue(permissionService.listByField(fieldId).isEmpty());
    }

    @Test
    void decideReturnsMatchingRule() {
        permissionService.grantPermission(new FieldPermissionService.GrantPermissionCommand(
                fieldId, "HR_MANAGER", "DEPT",
                true, true, "NONE", 5, 1L));

        FieldPermissionService.PermissionDecision d = permissionService.decide(
                fieldId, List.of("HR_MANAGER"), "DEPT");

        assertTrue(d.canView());
        assertTrue(d.canEdit());
        assertEquals("NONE", d.maskStrategy());
        assertEquals("RULE", d.source());
        assertEquals(5, d.priority());
    }

    @Test
    void decidePicksHighestPriorityAmongMultipleRules() {
        permissionService.grantPermission(new FieldPermissionService.GrantPermissionCommand(
                fieldId, "HR_MANAGER", "DEPT",
                true, false, "MASK_FULL", 1, 1L));
        permissionService.grantPermission(new FieldPermissionService.GrantPermissionCommand(
                fieldId, "HR_MANAGER", "ALL",
                true, true, "NONE", 10, 1L));

        // wantScope=DEPT 时两条规则都匹配，应取 priority=10 的
        FieldPermissionService.PermissionDecision d = permissionService.decide(
                fieldId, List.of("HR_MANAGER"), "DEPT");

        assertTrue(d.canEdit());
        assertEquals("NONE", d.maskStrategy());
        assertEquals(10, d.priority());
    }

    @Test
    void decideFallsBackToDefaultWhenNoRuleMatches() {
        // 无任何规则
        FieldPermissionService.PermissionDecision d = permissionService.decide(
                fieldId, List.of("HR_VIEWER"), "SELF");

        // HR_VIEWER 默认可看不可编辑，敏感字段脱敏
        assertTrue(d.canView());
        assertFalse(d.canEdit());
        assertEquals("DEFAULT", d.source());
    }

    @Test
    void decideDefaultForSuperAdminIsFullAccess() {
        FieldPermissionService.PermissionDecision d = permissionService.decide(
                fieldId, List.of("SUPER_ADMIN"), "ALL");

        assertTrue(d.canView());
        assertTrue(d.canEdit());
        assertEquals("NONE", d.maskStrategy());
        assertEquals("DEFAULT", d.source());
    }

    @Test
    void decideDefaultForHrManagerAllowsEditOnDeptScope() {
        FieldPermissionService.PermissionDecision d = permissionService.decide(
                fieldId, List.of("HR_MANAGER"), "DEPT");

        assertTrue(d.canView());
        assertTrue(d.canEdit());
    }

    @Test
    void decideDefaultForUnknownRoleDeniesAccess() {
        FieldPermissionService.PermissionDecision d = permissionService.decide(
                fieldId, List.of("UNKNOWN_ROLE"), "ALL");

        assertFalse(d.canView());
        assertFalse(d.canEdit());
        assertEquals("DENY", d.source());
    }

    @Test
    void dataScopeMatchSelfSubsetOfDept() {
        // 规则作用域为 DEPT，用户期望 SELF 应该匹配（DEPT ⊃ SELF）
        permissionService.grantPermission(new FieldPermissionService.GrantPermissionCommand(
                fieldId, "HR_VIEWER", "DEPT",
                true, false, "NONE", 0, 1L));

        FieldPermissionService.PermissionDecision d = permissionService.decide(
                fieldId, List.of("HR_VIEWER"), "SELF");

        assertTrue(d.canView());
        assertEquals("RULE", d.source());
    }

    @Test
    void dataScopeNoMatchWhenRuleScopeIsSmaller() {
        // 规则作用域为 SELF，用户期望 DEPT 不应该匹配
        permissionService.grantPermission(new FieldPermissionService.GrantPermissionCommand(
                fieldId, "HR_VIEWER", "SELF",
                true, false, "NONE", 100, 1L));

        FieldPermissionService.PermissionDecision d = permissionService.decide(
                fieldId, List.of("HR_VIEWER"), "DEPT");

        // 没有匹配的规则，走默认
        assertEquals("DEFAULT", d.source());
    }

    @Test
    void maskPhonePreservesPrefixAndSuffix() {
        assertEquals("138****1234", permissionService.maskValue("13812341234", "MASK_PHONE"));
    }

    @Test
    void maskEmailPreservesDomain() {
        assertEquals("ab***@example.com", permissionService.maskValue("abc@example.com", "MASK_EMAIL"));
    }

    @Test
    void maskIdCardPreservesHeadAndTail() {
        assertEquals("110101********1234",
                permissionService.maskValue("110101199001011234", "MASK_ID_CARD"));
    }

    @Test
    void maskFullReturnsAsterisks() {
        assertEquals("****", permissionService.maskValue("any_sensitive_value", "MASK_FULL"));
    }

    @Test
    void maskNoneReturnsOriginal() {
        assertEquals("原始值", permissionService.maskValue("原始值", "NONE"));
        assertEquals("原始值", permissionService.maskValue("原始值", null));
    }

    @Test
    void crossTenantIsolation() {
        TenantContext.setTenantId(7L);
        permissionService.grantPermission(new FieldPermissionService.GrantPermissionCommand(
                fieldId, "HR_VIEWER", "ALL", true, false, "NONE", 0, 1L));

        // 切换租户
        TenantContext.setTenantId(8L);
        // 看不到租户 7 的权限规则
        assertTrue(permissionService.listByField(fieldId).isEmpty());

        // 决策时也走默认（无规则）
        FieldPermissionService.PermissionDecision d = permissionService.decide(
                fieldId, List.of("HR_VIEWER"), "ALL");
        assertEquals("DEFAULT", d.source());
    }
}
