package com.hr.screener.metadata;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FieldMappingRepository extends JpaRepository<FieldMapping, Long> {

    Optional<FieldMapping> findByIdAndTenantId(Long id, Long tenantId);

    List<FieldMapping> findByTenantIdAndFieldId(Long tenantId, Long fieldId);

    List<FieldMapping> findByTenantIdAndConnectorType(Long tenantId, String connectorType);

    List<FieldMapping> findByTenantIdAndConnectorTypeAndDirection(
            Long tenantId, String connectorType, String direction);

    List<FieldMapping> findByTenantIdAndConnectorTypeAndIsActiveTrue(Long tenantId, String connectorType);

    /** 同字段、连接器、外部字段、方向的重复映射检查（用于幂等） */
    Optional<FieldMapping> findByTenantIdAndFieldIdAndConnectorTypeAndExternalFieldAndDirection(
            Long tenantId, Long fieldId, String connectorType, String externalField, String direction);

    /** 引用计数：用于判断字段是否被映射引用（禁止删除） */
    long countByTenantIdAndFieldId(Long tenantId, Long fieldId);
}
