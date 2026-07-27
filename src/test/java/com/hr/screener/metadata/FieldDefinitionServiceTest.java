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
 * 字段定义服务测试。
 *
 * <p>覆盖：
 * <ul>
 *   <li>创建字段（编码唯一性、租户隔离）</li>
 *   <li>发布字段生成新版本（version 递增）</li>
 *   <li>字段编码发布后不可修改</li>
 *   <li>停用字段（DEPRECATED）</li>
 *   <li>引用中的字段禁止删除（被权限/映射/赋值引用）</li>
 *   <li>系统字段禁止删除</li>
 *   <li>DRAFT 无引用字段可物理删除</li>
 *   <li>审计日志写入</li>
 *   <li>跨租户隔离</li>
 * </ul>
 */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import({FieldDefinitionService.class, FieldValueService.class, FieldMappingService.class})
class FieldDefinitionServiceTest {

    @Autowired
    private FieldDefinitionService definitionService;

    @Autowired
    private FieldValueService valueService;

    @Autowired
    private FieldMappingService mappingService;

    @Autowired
    private FieldDefinitionRepository definitions;

    @Autowired
    private FieldPermissionRepository permissions;

    @Autowired
    private FieldChangeLogRepository changeLogs;

    @BeforeEach
    void setup() {
        TenantContext.setTenantId(7L);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void createDefinitionSucceedsWithUniqueCode() {
        FieldDefinition def = definitionService.createDefinition(
                new FieldDefinitionService.CreateDefinitionCommand(
                        "CANDIDATE", "candidate_source", "STRING",
                        false, "候选人来源", 1L));

        assertNotNull(def.getId());
        assertEquals("DRAFT", def.getStatus());
        assertEquals("candidate_source", def.getFieldCode());
        assertEquals(7L, def.getTenantId());
    }

    @Test
    void createDefinitionRejectsDuplicateCode() {
        definitionService.createDefinition(new FieldDefinitionService.CreateDefinitionCommand(
                "CANDIDATE", "dup_code", "STRING", false, null, 1L));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                definitionService.createDefinition(new FieldDefinitionService.CreateDefinitionCommand(
                        "CANDIDATE", "dup_code", "STRING", false, null, 1L)));
        assertTrue(ex.getMessage().contains("字段编码已存在"));
    }

    @Test
    void sameCodeAllowedAcrossDifferentObjectTypes() {
        definitionService.createDefinition(new FieldDefinitionService.CreateDefinitionCommand(
                "CANDIDATE", "shared_remark", "STRING", false, null, 1L));
        // 同编码不同 objectType 允许
        FieldDefinition def2 = definitionService.createDefinition(
                new FieldDefinitionService.CreateDefinitionCommand(
                        "RESUME", "shared_remark", "STRING", false, null, 1L));
        assertNotNull(def2.getId());
    }

    @Test
    void publishVersionIncrementsVersionNumber() {
        Long fid = createDraftField("pf1", "STRING");

        FieldVersion v1 = definitionService.publishVersion(fid,
                new FieldDefinitionService.PublishVersionCommand(
                        "显示名1", 1, false, true, true,
                        null, null, null, null, 1L));
        assertEquals(1, v1.getVersion());
        assertNotNull(v1.getPublishedAt());

        FieldVersion v2 = definitionService.publishVersion(fid,
                new FieldDefinitionService.PublishVersionCommand(
                        "显示名2", 1, true, true, true,
                        null, null, null, null, 1L));
        assertEquals(2, v2.getVersion());
        assertEquals(v1.getId(), v2.getPrevVersionId());

        FieldDefinition def = definitionService.getDefinition(fid);
        assertEquals("PUBLISHED", def.getStatus());
        assertEquals(v2.getId(), def.getCurrentVersionId());
    }

    @Test
    void publishedFieldCodeCannotBeModified() {
        Long fid = createDraftField("lock_code", "STRING");
        definitionService.publishVersion(fid, new FieldDefinitionService.PublishVersionCommand(
                "测试", 1, false, true, true, null, null, null, null, 1L));

        // 修改 description 允许
        definitionService.updateDefinition(fid, new FieldDefinitionService.UpdateDefinitionCommand(
                null, null, "新描述", 1L));

        // 修改 fieldCode 禁止
        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                definitionService.updateDefinition(fid, new FieldDefinitionService.UpdateDefinitionCommand(
                        "new_code", null, null, 1L)));
        assertTrue(ex.getMessage().contains("字段编码发布后不可修改"));
    }

    @Test
    void deprecatedFieldCodeCannotBeModified() {
        Long fid = createDraftField("dep_code", "STRING");
        definitionService.publishVersion(fid, new FieldDefinitionService.PublishVersionCommand(
                "测试", 1, false, true, true, null, null, null, null, 1L));
        definitionService.deprecate(fid, 1L);

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                definitionService.updateDefinition(fid, new FieldDefinitionService.UpdateDefinitionCommand(
                        "new_dep_code", null, null, 1L)));
        assertTrue(ex.getMessage().contains("字段已停用"));
    }

    @Test
    void deprecateChangesStatusAndWritesLog() {
        Long fid = createDraftField("dep_field", "STRING");
        definitionService.publishVersion(fid, new FieldDefinitionService.PublishVersionCommand(
                "测试", 1, false, true, true, null, null, null, null, 1L));

        FieldDefinition dep = definitionService.deprecate(fid, 1L);
        assertEquals("DEPRECATED", dep.getStatus());

        List<FieldChangeLog> logs = definitionService.listChangeLogs("DEFINITION", fid, null);
        assertTrue(logs.stream().anyMatch(l -> "DEPRECATE".equals(l.getAction())));
    }

    @Test
    void deleteDraftFieldWithoutReferencesSucceeds() {
        Long fid = createDraftField("del_draft", "STRING");

        definitionService.deleteDefinition(fid, 1L);

        assertFalse(definitions.findById(fid).isPresent());
        // 审计日志保留
        List<FieldChangeLog> logs = definitionService.listChangeLogs("DEFINITION", fid, null);
        assertTrue(logs.stream().anyMatch(l -> "DELETE".equals(l.getAction())));
    }

    @Test
    void deleteRejectsSystemField() {
        Long fid = definitionService.createDefinition(
                new FieldDefinitionService.CreateDefinitionCommand(
                        "CANDIDATE", "sys_field", "STRING",
                        true, "系统字段", 1L)).getId();

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                definitionService.deleteDefinition(fid, 1L));
        assertTrue(ex.getMessage().contains("系统字段禁止删除"));
    }

    @Test
    void deleteRejectsFieldWithPermissionReference() {
        Long fid = createDraftField("perm_ref", "STRING");

        // 直接落库一条权限规则（绕过服务，模拟已有引用）
        FieldPermission p = new FieldPermission();
        p.setFieldId(fid);
        p.setRoleCode("HR_VIEWER");
        p.setDataScope("ALL");
        p.setCanView(true);
        p.setCanEdit(false);
        p.setMaskStrategy("NONE");
        p.setPriority(0);
        permissions.save(p);

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                definitionService.deleteDefinition(fid, 1L));
        assertTrue(ex.getMessage().contains("字段已被引用"));
    }

    @Test
    void deleteRejectsFieldWithValueReference() {
        Long fid = createDraftField("val_ref", "STRING");
        definitionService.publishVersion(fid, new FieldDefinitionService.PublishVersionCommand(
                "测试", 1, false, true, true, null, null, null, null, 1L));
        valueService.setValue(new FieldValueService.SetValueCommand(fid, 100L, "abc", 1L));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                definitionService.deleteDefinition(fid, 1L));
        assertTrue(ex.getMessage().contains("字段已被引用"));
    }

    @Test
    void deleteRejectsFieldWithMappingReference() {
        Long fid = createDraftField("map_ref", "STRING");
        mappingService.createMapping(new FieldMappingService.CreateMappingCommand(
                fid, "JDY", "ext_field", "外部字段",
                "INBOUND", null, null, true, 1L));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                definitionService.deleteDefinition(fid, 1L));
        assertTrue(ex.getMessage().contains("字段已被引用"));
    }

    @Test
    void deleteRejectsPublishedField() {
        Long fid = createDraftField("pub_del", "STRING");
        definitionService.publishVersion(fid, new FieldDefinitionService.PublishVersionCommand(
                "测试", 1, false, true, true, null, null, null, null, 1L));

        // 已发布字段无引用，仍禁止物理删除
        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                definitionService.deleteDefinition(fid, 1L));
        assertTrue(ex.getMessage().contains("非 DRAFT 字段禁止物理删除"));
    }

    @Test
    void addOptionRejectsDuplicateCode() {
        Long fid = createDraftField("enum_field", "ENUM");
        definitionService.addOption(fid, new FieldDefinitionService.AddOptionCommand(
                "OPT1", "选项1", 1, true, null, 1L));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                definitionService.addOption(fid, new FieldDefinitionService.AddOptionCommand(
                        "OPT1", "重复选项", 2, true, null, 1L)));
        assertTrue(ex.getMessage().contains("选项编码已存在"));
    }

    @Test
    void listOptionsReturnsOnlyActiveWhenFiltered() {
        Long fid = createDraftField("opt_filter", "ENUM");
        definitionService.addOption(fid, new FieldDefinitionService.AddOptionCommand(
                "A", "A", 1, true, null, 1L));
        definitionService.addOption(fid, new FieldDefinitionService.AddOptionCommand(
                "B", "B", 2, true, null, 1L));

        List<FieldOption> all = definitionService.listOptions(fid, false);
        assertEquals(2, all.size());

        // 停用 A
        FieldOption a = all.stream().filter(o -> "A".equals(o.getOptionCode())).findFirst().orElseThrow();
        definitionService.toggleOption(a.getId(), false, 1L);

        List<FieldOption> active = definitionService.listOptions(fid, true);
        assertEquals(1, active.size());
        assertEquals("B", active.get(0).getOptionCode());
    }

    @Test
    void changeLogsAppendOnlyAcrossActions() {
        Long fid = createDraftField("log_field", "STRING");
        definitionService.publishVersion(fid, new FieldDefinitionService.PublishVersionCommand(
                "测试", 1, false, true, true, null, null, null, null, 1L));
        definitionService.deprecate(fid, 1L);

        List<FieldChangeLog> logs = definitionService.listChangeLogs(null, null, fid);
        // 至少：CREATE(DEFINITION) + PUBLISH(VERSION) + UPDATE(DEFINITION) + DEPRECATE(DEFINITION)
        assertTrue(logs.size() >= 4);
        assertTrue(logs.stream().anyMatch(l -> "CREATE".equals(l.getAction())));
        assertTrue(logs.stream().anyMatch(l -> "PUBLISH".equals(l.getAction())));
        assertTrue(logs.stream().anyMatch(l -> "DEPRECATE".equals(l.getAction())));
    }

    @Test
    void crossTenantIsolation() {
        TenantContext.setTenantId(7L);
        Long fidA = createDraftField("iso_field", "STRING");
        definitionService.publishVersion(fidA, new FieldDefinitionService.PublishVersionCommand(
                "A", 1, false, true, true, null, null, null, null, 1L));

        // 切换租户
        TenantContext.setTenantId(8L);
        // 看不到租户 7 的字段
        assertTrue(definitionService.listDefinitions("CANDIDATE", null).isEmpty());
        // 通过 ID 访问也禁止
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                definitionService.getDefinition(fidA));
        assertTrue(ex.getMessage().contains("字段定义不存在"));

        // 租户 8 创建同编码字段允许
        Long fidB = createDraftField("iso_field", "STRING");
        assertNotEquals(fidA, fidB);
    }

    // ===== 辅助 =====

    private Long createDraftField(String code, String type) {
        return definitionService.createDefinition(
                new FieldDefinitionService.CreateDefinitionCommand(
                        "CANDIDATE", code, type, false, null, 1L)).getId();
    }
}
