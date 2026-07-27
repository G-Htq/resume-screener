package com.hr.screener.metadata;

import com.hr.screener.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 字段映射服务 — 连接器外部字段与本地字段的映射管理。
 *
 * <p>用于简道云（JDY）/钉钉（DINGTALK）等外部系统与本地字段的同步映射，
 * 支持方向（INBOUND/OUTBOUND/BIDIRECTIONAL）和可选转换器。
 */
@Service
public class FieldMappingService {

    private final FieldMappingRepository mappings;
    private final FieldDefinitionRepository definitions;
    private final FieldChangeLogRepository changeLogs;

    public FieldMappingService(FieldMappingRepository mappings,
                               FieldDefinitionRepository definitions,
                               FieldChangeLogRepository changeLogs) {
        this.mappings = mappings;
        this.definitions = definitions;
        this.changeLogs = changeLogs;
    }

    @Transactional
    public FieldMapping createMapping(CreateMappingCommand cmd) {
        Long tenantId = TenantContext.getTenantId();
        definitions.findByIdAndTenantId(cmd.fieldId(), tenantId)
                .orElseThrow(() -> new IllegalArgumentException("字段定义不存在: " + cmd.fieldId()));

        validateConnectorType(cmd.connectorType());
        validateDirection(cmd.direction());

        mappings.findByTenantIdAndFieldIdAndConnectorTypeAndExternalFieldAndDirection(
                        tenantId, cmd.fieldId(), cmd.connectorType(),
                        cmd.externalField(), cmd.direction())
                .ifPresent(existing -> {
                    throw new IllegalStateException("映射已存在");
                });

        FieldMapping m = new FieldMapping();
        m.setFieldId(cmd.fieldId());
        m.setConnectorType(cmd.connectorType());
        m.setExternalField(cmd.externalField());
        m.setExternalLabel(cmd.externalLabel());
        m.setDirection(cmd.direction());
        m.setTransformer(cmd.transformer());
        m.setTransformerConfig(cmd.transformerConfig());
        m.setIsActive(cmd.isActive() == null || cmd.isActive());
        FieldMapping saved = mappings.save(m);

        changeLogs.save(buildLog("MAPPING", saved.getId(), cmd.fieldId(),
                "CREATE", cmd.operatedBy()));
        return saved;
    }

    public List<FieldMapping> listByField(Long fieldId) {
        Long tenantId = TenantContext.getTenantId();
        return mappings.findByTenantIdAndFieldId(tenantId, fieldId);
    }

    public List<FieldMapping> listByConnector(String connectorType, String direction, boolean onlyActive) {
        Long tenantId = TenantContext.getTenantId();
        if (onlyActive) {
            return mappings.findByTenantIdAndConnectorTypeAndIsActiveTrue(tenantId, connectorType);
        }
        if (direction != null) {
            return mappings.findByTenantIdAndConnectorTypeAndDirection(
                    tenantId, connectorType, direction);
        }
        return mappings.findByTenantIdAndConnectorType(tenantId, connectorType);
    }

    @Transactional
    public FieldMapping toggleMapping(Long mappingId, boolean active, Long operatedBy) {
        Long tenantId = TenantContext.getTenantId();
        FieldMapping m = mappings.findByIdAndTenantId(mappingId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("映射不存在: " + mappingId));
        m.setIsActive(active);
        FieldMapping saved = mappings.save(m);
        changeLogs.save(buildLog("MAPPING", saved.getId(), saved.getFieldId(),
                "UPDATE", operatedBy));
        return saved;
    }

    @Transactional
    public void deleteMapping(Long mappingId, Long operatedBy) {
        Long tenantId = TenantContext.getTenantId();
        FieldMapping m = mappings.findByIdAndTenantId(mappingId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("映射不存在: " + mappingId));
        mappings.delete(m);
        changeLogs.save(buildLog("MAPPING", mappingId, m.getFieldId(),
                "DELETE", operatedBy));
    }

    private void validateConnectorType(String t) {
        if (t == null || !List.of("JDY", "DINGTALK").contains(t)) {
            throw new IllegalArgumentException("不支持的连接器类型: " + t);
        }
    }

    private void validateDirection(String d) {
        if (d == null || !List.of("INBOUND", "OUTBOUND", "BIDIRECTIONAL").contains(d)) {
            throw new IllegalArgumentException("不支持的方向: " + d);
        }
    }

    private FieldChangeLog buildLog(String entityType, Long entityId, Long fieldId,
                                    String action, Long operatedBy) {
        FieldChangeLog log = new FieldChangeLog();
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        log.setFieldId(fieldId);
        log.setAction(action);
        log.setOperatedBy(operatedBy);
        log.setOperatedAt(LocalDateTime.now());
        return log;
    }

    public record CreateMappingCommand(
            Long fieldId, String connectorType, String externalField, String externalLabel,
            String direction, String transformer, String transformerConfig,
            Boolean isActive, Long operatedBy) { }
}
