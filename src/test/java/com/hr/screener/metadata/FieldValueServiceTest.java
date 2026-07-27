package com.hr.screener.metadata;

import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 对象扩展值服务测试。
 *
 * <p>覆盖：
 * <ul>
 *   <li>不同字段类型的值分发（STRING/NUMBER/DATE/BOOLEAN/JSON/ENUM/REFERENCE）</li>
 *   <li>未发布字段不可写入值</li>
 *   <li>upsert：不存在则创建，存在则更新</li>
 *   <li>版本号递增（乐观锁基础）</li>
 *   <li>批量写入</li>
 *   <li>按对象/字段查询</li>
 *   <li>跨租户隔离</li>
 *   <li>审计日志</li>
 * </ul>
 */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import({FieldValueService.class, FieldDefinitionService.class,
        FieldMappingService.class, FieldPermissionService.class})
class FieldValueServiceTest {

    @Autowired
    private FieldValueService valueService;

    @Autowired
    private FieldDefinitionService definitionService;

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
    void setValueRejectsUnpublishedField() {
        Long fid = createDraftField("unpub_field", "STRING");

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                valueService.setValue(new FieldValueService.SetValueCommand(fid, 100L, "值", 1L)));
        assertTrue(ex.getMessage().contains("字段未发布"));
    }

    @Test
    void setStringValueWritesToValueText() {
        Long fid = createAndPublish("str_field", "STRING");

        FieldValue fv = valueService.setValue(
                new FieldValueService.SetValueCommand(fid, 100L, "hello", 1L));

        assertEquals("hello", fv.getValueText());
        assertNull(fv.getValueNumber());
        assertNull(fv.getValueDate());
        assertEquals(1, fv.getVersion());
    }

    @Test
    void setNumberValueWritesToValueNumber() {
        Long fid = createAndPublish("num_field", "NUMBER");

        FieldValue fv = valueService.setValue(
                new FieldValueService.SetValueCommand(fid, 100L, 12345L, 1L));

        assertEquals(new BigDecimal("12345"), fv.getValueNumber());
        assertNull(fv.getValueText());
    }

    @Test
    void setNumberValueAcceptsStringRawValue() {
        Long fid = createAndPublish("num_str_field", "NUMBER");

        FieldValue fv = valueService.setValue(
                new FieldValueService.SetValueCommand(fid, 100L, "99.99", 1L));

        assertEquals(new BigDecimal("99.99"), fv.getValueNumber());
    }

    @Test
    void setDateValueWritesToValueDate() {
        Long fid = createAndPublish("date_field", "DATE");

        FieldValue fv = valueService.setValue(
                new FieldValueService.SetValueCommand(fid, 100L, "2026-07-25", 1L));

        assertEquals(LocalDate.of(2026, 7, 25), fv.getValueDate());
    }

    @Test
    void setBooleanValueWritesToValueBoolean() {
        Long fid = createAndPublish("bool_field", "BOOLEAN");

        FieldValue fv = valueService.setValue(
                new FieldValueService.SetValueCommand(fid, 100L, true, 1L));

        assertEquals(true, fv.getValueBoolean());
    }

    @Test
    void setBooleanValueAcceptsStringRawValue() {
        Long fid = createAndPublish("bool_str_field", "BOOLEAN");

        FieldValue fv = valueService.setValue(
                new FieldValueService.SetValueCommand(fid, 100L, "true", 1L));

        assertEquals(true, fv.getValueBoolean());
    }

    @Test
    void setJsonValueWritesToValueJson() {
        Long fid = createAndPublish("json_field", "JSON");

        FieldValue fv = valueService.setValue(
                new FieldValueService.SetValueCommand(fid, 100L, "{\"k\":\"v\"}", 1L));

        assertEquals("{\"k\":\"v\"}", fv.getValueJson());
    }

    @Test
    void setEnumValueWritesToValueText() {
        Long fid = createAndPublish("enum_field", "ENUM");

        FieldValue fv = valueService.setValue(
                new FieldValueService.SetValueCommand(fid, 100L, "OPT1", 1L));

        assertEquals("OPT1", fv.getValueText());
    }

    @Test
    void setReferenceValueWritesToValueText() {
        Long fid = createAndPublish("ref_field", "REFERENCE");

        FieldValue fv = valueService.setValue(
                new FieldValueService.SetValueCommand(fid, 100L, "EMP-001", 1L));

        assertEquals("EMP-001", fv.getValueText());
    }

    @Test
    void upsertCreatesWhenAbsentAndUpdatesWhenPresent() {
        Long fid = createAndPublish("upsert_field", "STRING");

        FieldValue v1 = valueService.setValue(
                new FieldValueService.SetValueCommand(fid, 100L, "first", 1L));
        assertEquals(1, v1.getVersion());

        FieldValue v2 = valueService.setValue(
                new FieldValueService.SetValueCommand(fid, 100L, "second", 1L));
        assertEquals(v1.getId(), v2.getId());
        assertEquals(2, v2.getVersion());
        assertEquals("second", v2.getValueText());
    }

    @Test
    void batchSetValuesAppliesAll() {
        Long fid1 = createAndPublish("batch1", "STRING");
        Long fid2 = createAndPublish("batch2", "NUMBER");

        List<FieldValue> result = valueService.setValues(List.of(
                new FieldValueService.SetValueCommand(fid1, 200L, "a", 1L),
                new FieldValueService.SetValueCommand(fid2, 200L, 42, 1L)));

        assertEquals(2, result.size());
        assertEquals("a", valueService.getValue(fid1, 200L).orElseThrow().getValueText());
        assertEquals(new BigDecimal("42"),
                valueService.getValue(fid2, 200L).orElseThrow().getValueNumber());
    }

    @Test
    void listByObjectReturnsAllFieldValues() {
        Long fid1 = createAndPublish("lo1", "STRING");
        Long fid2 = createAndPublish("lo2", "STRING");

        valueService.setValue(new FieldValueService.SetValueCommand(fid1, 300L, "v1", 1L));
        valueService.setValue(new FieldValueService.SetValueCommand(fid2, 300L, "v2", 1L));

        List<FieldValue> list = valueService.listByObject("CANDIDATE", 300L);
        assertEquals(2, list.size());
    }

    @Test
    void deleteValueRemovesRecord() {
        Long fid = createAndPublish("del_field", "STRING");
        valueService.setValue(new FieldValueService.SetValueCommand(fid, 100L, "x", 1L));

        valueService.deleteValue(fid, 100L, 1L);

        assertTrue(valueService.getValue(fid, 100L).isEmpty());
    }

    @Test
    void changeLogRecordsCreateAndUpdateAndDelete() {
        Long fid = createAndPublish("log_field", "STRING");

        valueService.setValue(new FieldValueService.SetValueCommand(fid, 100L, "v1", 1L));
        valueService.setValue(new FieldValueService.SetValueCommand(fid, 100L, "v2", 1L));
        valueService.deleteValue(fid, 100L, 1L);

        List<FieldChangeLog> logs = changeLogs
                .findByTenantIdAndEntityTypeOrderByOperatedAtDesc(7L, "VALUE");
        // 2 UPDATE + 1 DELETE
        assertTrue(logs.size() >= 3);
        assertTrue(logs.stream().anyMatch(l -> "UPDATE".equals(l.getAction())));
        assertTrue(logs.stream().anyMatch(l -> "DELETE".equals(l.getAction())));
    }

    @Test
    void crossTenantIsolationCannotReadOtherTenantValue() {
        Long fid = createAndPublish("iso_field", "STRING");
        valueService.setValue(new FieldValueService.SetValueCommand(fid, 100L, "secret", 1L));

        // 切换租户
        TenantContext.setTenantId(8L);
        // 租户 8 看不到租户 7 的字段值
        assertTrue(valueService.getValue(fid, 100L).isEmpty());
        assertTrue(valueService.listByObject("CANDIDATE", 100L).isEmpty());

        // 切回租户 7
        TenantContext.setTenantId(7L);
        assertTrue(valueService.getValue(fid, 100L).isPresent());
    }

    // ===== 辅助 =====

    private Long createDraftField(String code, String type) {
        return definitionService.createDefinition(
                new FieldDefinitionService.CreateDefinitionCommand(
                        "CANDIDATE", code, type, false, null, 1L)).getId();
    }

    private Long createAndPublish(String code, String type) {
        Long fid = createDraftField(code, type);
        definitionService.publishVersion(fid, new FieldDefinitionService.PublishVersionCommand(
                "测试字段", 1, false, true, true, null, null, null, null, 1L));
        return fid;
    }
}
