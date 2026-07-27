package com.hr.screener.integration.service;

import com.hr.screener.integration.model.ExternalRecordMapping;
import com.hr.screener.integration.repository.ExternalRecordMappingRepository;
import com.hr.screener.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * 外部记录映射辅助服务。
 *
 * <p>所有同步类（钉钉组织/员工、简道云表单等）共享此服务，统一封装：
 * <ul>
 *   <li>upsert：按 (tenantId, connectorType, objectType, externalId) 查找，存在则更新版本/哈希，不存在则新建</li>
 *   <li>reverse lookup：本地实体 → 外部 ID</li>
 *   <li>对账：按 connectorType/objectType 列出所有映射，统计存活/墓碑数量</li>
 * </ul>
 */
@Service
public class ExternalRecordMappingService {

    private final ExternalRecordMappingRepository mappings;

    public ExternalRecordMappingService(ExternalRecordMappingRepository mappings) {
        this.mappings = mappings;
    }

    /**
     * Upsert 映射：本地 localId 已有则更新，否则新建。
     *
     * @param objectType 外部对象类型，例如 DEPARTMENT / EMPLOYEE
     * @param localType  本地实体类型，例如 DEPARTMENT / EMPLOYEE
     * @return 落库后的映射实体
     */
    @Transactional
    public ExternalRecordMapping upsert(String connectorType, String objectType, String externalId,
                                        String localType, Long localId,
                                        String externalVersion, String contentHash) {
        Long tenantId = requireTenant();
        ExternalRecordMapping mapping = mappings
                .findByTenantIdAndConnectorTypeAndObjectTypeAndExternalId(
                        tenantId, connectorType, objectType, externalId)
                .orElseGet(ExternalRecordMapping::new);
        boolean isNew = mapping.getId() == null;
        if (!isNew) {
            // 内容未变化时跳过写
            if (sameContent(mapping, externalVersion, contentHash)) {
                if (mapping.isTombstone()) {
                    mapping.setTombstone(false);
                    return mappings.save(mapping);
                }
                return mapping;
            }
        }
        mapping.setConnectorType(connectorType);
        mapping.setObjectType(objectType);
        mapping.setExternalId(externalId);
        mapping.setLocalType(localType);
        mapping.setLocalId(localId);
        mapping.setExternalVersion(externalVersion);
        mapping.setContentHash(contentHash);
        mapping.setTombstone(false);
        return mappings.save(mapping);
    }

    /** 标记映射为墓碑（本地记录已删除，但保留映射用于幂等） */
    @Transactional
    public void markTombstone(String connectorType, String objectType, String externalId) {
        Long tenantId = requireTenant();
        mappings.findByTenantIdAndConnectorTypeAndObjectTypeAndExternalId(
                        tenantId, connectorType, objectType, externalId)
                .ifPresent(m -> {
                    m.setTombstone(true);
                    mappings.save(m);
                });
    }

    @Transactional(readOnly = true)
    public Optional<ExternalRecordMapping> find(String connectorType, String objectType, String externalId) {
        Long tenantId = requireTenant();
        return mappings.findByTenantIdAndConnectorTypeAndObjectTypeAndExternalId(
                tenantId, connectorType, objectType, externalId);
    }

    @Transactional(readOnly = true)
    public Optional<ExternalRecordMapping> findByLocal(String connectorType, String localType, Long localId) {
        Long tenantId = requireTenant();
        return mappings.findByTenantIdAndConnectorTypeAndLocalTypeAndLocalId(
                tenantId, connectorType, localType, localId);
    }

    @Transactional(readOnly = true)
    public List<ExternalRecordMapping> listByObject(String connectorType, String objectType) {
        Long tenantId = requireTenant();
        return mappings.findByTenantIdAndConnectorTypeAndObjectType(tenantId, connectorType, objectType);
    }

    @Transactional(readOnly = true)
    public long countAlive(String connectorType, String objectType) {
        Long tenantId = requireTenant();
        return mappings.countByTenantIdAndConnectorTypeAndObjectTypeAndTombstone(
                tenantId, connectorType, objectType, false);
    }

    /** 反查外部ID时使用的轻量结果 */
    public record Lookup(Long localId, String contentHash, boolean tombstone) { }

    private boolean sameContent(ExternalRecordMapping m, String externalVersion, String contentHash) {
        if (externalVersion != null && !externalVersion.equals(m.getExternalVersion())) return false;
        if (contentHash != null && !contentHash.equals(m.getContentHash())) return false;
        return true;
    }

    private Long requireTenant() {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) throw new IllegalStateException("缺少租户上下文");
        return tenantId;
    }
}
