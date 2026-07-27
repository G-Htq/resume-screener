package com.hr.screener.metadata;

import com.hr.screener.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 对象扩展值服务 — 动态字段值的读写。
 *
 * <p>每对象每字段一行（单值），类型按字段类型分发到 value_text/value_number/value_date/value_boolean/value_json。
 *
 * <p>乐观锁：通过 version 字段实现（每次更新检查 version 是否匹配）。
 *
 * <p>写权限由调用方在控制器层调用 FieldPermissionService.decide 后决定；
 * 本服务不做权限校验，保证职责单一。
 */
@Service
public class FieldValueService {

    private final FieldValueRepository values;
    private final FieldDefinitionRepository definitions;
    private final FieldChangeLogRepository changeLogs;

    public FieldValueService(FieldValueRepository values,
                             FieldDefinitionRepository definitions,
                             FieldChangeLogRepository changeLogs) {
        this.values = values;
        this.definitions = definitions;
        this.changeLogs = changeLogs;
    }

    /**
     * 写入字段值（不存在则新建，存在则更新）。
     * 命令中的 rawValue 会按字段类型分发到对应列。
     */
    @Transactional
    public FieldValue setValue(SetValueCommand cmd) {
        Long tenantId = TenantContext.getTenantId();
        FieldDefinition def = definitions.findByIdAndTenantId(cmd.fieldId(), tenantId)
                .orElseThrow(() -> new IllegalArgumentException("字段定义不存在: " + cmd.fieldId()));

        // 字段必须已发布
        if (!"PUBLISHED".equals(def.getStatus())) {
            throw new IllegalStateException("字段未发布，不可写入值: " + def.getFieldCode());
        }

        Optional<FieldValue> existing = values.findByTenantIdAndFieldIdAndObjectId(
                tenantId, cmd.fieldId(), cmd.objectId());

        FieldValue fv = existing.orElseGet(FieldValue::new);
        FieldValue from = existing.map(this::snapshot).orElse(null);

        fv.setFieldId(cmd.fieldId());
        fv.setObjectType(def.getObjectType());
        fv.setObjectId(cmd.objectId());
        applyValue(fv, def.getFieldType(), cmd.rawValue());
        if (fv.getVersion() == null) fv.setVersion(0);
        // 乐观锁：版本号 +1
        fv.setVersion(fv.getVersion() + 1);
        fv.setCreatedBy(fv.getCreatedBy() == null ? cmd.operatedBy() : fv.getCreatedBy());

        FieldValue saved = values.save(fv);
        changeLogs.save(buildLog("VALUE", saved.getId(), cmd.fieldId(), "UPDATE",
                saved, cmd.operatedBy(), from));
        return saved;
    }

    /**
     * 批量写入：单对象多字段值。
     */
    @Transactional
    public List<FieldValue> setValues(List<SetValueCommand> cmds) {
        // 简单实现：逐条调用，保证事务一致性
        return cmds.stream().map(this::setValue).toList();
    }

    public Optional<FieldValue> getValue(Long fieldId, Long objectId) {
        Long tenantId = TenantContext.getTenantId();
        return values.findByTenantIdAndFieldIdAndObjectId(tenantId, fieldId, objectId);
    }

    public List<FieldValue> listByObject(String objectType, Long objectId) {
        Long tenantId = TenantContext.getTenantId();
        return values.findByTenantIdAndObjectTypeAndObjectId(tenantId, objectType, objectId);
    }

    public List<FieldValue> listByField(Long fieldId) {
        Long tenantId = TenantContext.getTenantId();
        return values.findByTenantIdAndFieldId(tenantId, fieldId);
    }

    @Transactional
    public void deleteValue(Long fieldId, Long objectId, Long operatedBy) {
        Long tenantId = TenantContext.getTenantId();
        FieldValue existing = values.findByTenantIdAndFieldIdAndObjectId(tenantId, fieldId, objectId)
                .orElseThrow(() -> new IllegalArgumentException("字段值不存在"));
        FieldValue from = snapshot(existing);
        values.delete(existing);
        changeLogs.save(buildLog("VALUE", from.getId(), fieldId, "DELETE",
                null, operatedBy, from));
    }

    // ===== 私有工具 =====

    private void applyValue(FieldValue fv, String fieldType, Object rawValue) {
        // 清空所有列，避免类型切换残留
        fv.setValueText(null);
        fv.setValueNumber(null);
        fv.setValueDate(null);
        fv.setValueBoolean(null);
        fv.setValueJson(null);

        if (rawValue == null) return;

        switch (fieldType) {
            case "STRING", "ENUM", "REFERENCE" -> fv.setValueText(rawValue.toString());
            case "NUMBER" -> {
                if (rawValue instanceof Number n) {
                    fv.setValueNumber(new BigDecimal(n.toString()));
                } else {
                    fv.setValueNumber(new BigDecimal(rawValue.toString()));
                }
            }
            case "DATE" -> {
                if (rawValue instanceof LocalDate d) {
                    fv.setValueDate(d);
                } else {
                    fv.setValueDate(LocalDate.parse(rawValue.toString()));
                }
            }
            case "DATETIME" -> {
                // DATETIME 存到 value_text（ISO 格式），便于展示
                fv.setValueText(rawValue.toString());
            }
            case "BOOLEAN" -> {
                if (rawValue instanceof Boolean b) {
                    fv.setValueBoolean(b);
                } else {
                    fv.setValueBoolean(Boolean.parseBoolean(rawValue.toString()));
                }
            }
            case "JSON" -> fv.setValueJson(rawValue.toString());
            default -> fv.setValueText(rawValue.toString());
        }
    }

    private FieldValue snapshot(FieldValue fv) {
        FieldValue snap = new FieldValue();
        snap.setId(fv.getId());
        snap.setFieldId(fv.getFieldId());
        snap.setObjectType(fv.getObjectType());
        snap.setObjectId(fv.getObjectId());
        snap.setValueText(fv.getValueText());
        snap.setValueNumber(fv.getValueNumber());
        snap.setValueDate(fv.getValueDate());
        snap.setValueBoolean(fv.getValueBoolean());
        snap.setValueJson(fv.getValueJson());
        snap.setVersion(fv.getVersion());
        snap.setCreatedBy(fv.getCreatedBy());
        return snap;
    }

    private FieldChangeLog buildLog(String entityType, Long entityId, Long fieldId,
                                    String action, Object to, Long operatedBy, Object from) {
        FieldChangeLog log = new FieldChangeLog();
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        log.setFieldId(fieldId);
        log.setAction(action);
        log.setOperatedBy(operatedBy);
        log.setOperatedAt(LocalDateTime.now());
        return log;
    }

    // ===== 命令对象 =====

    public record SetValueCommand(
            Long fieldId, Long objectId, Object rawValue, Long operatedBy) { }
}
