package com.hr.screener.integration.repository;

import com.hr.screener.integration.model.ExternalRecordMapping;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExternalRecordMappingRepository extends JpaRepository<ExternalRecordMapping, Long> {
    Optional<ExternalRecordMapping> findByTenantIdAndConnectorTypeAndObjectTypeAndExternalId(
            Long tenantId, String connectorType, String objectType, String externalId);

    List<ExternalRecordMapping> findByTenantIdOrderByCreatedAtDesc(Long tenantId);

    List<ExternalRecordMapping> findByTenantIdAndConnectorTypeAndObjectType(
            Long tenantId, String connectorType, String objectType);

    long countByTenantIdAndConnectorTypeAndObjectTypeAndTombstone(
            Long tenantId, String connectorType, String objectType, boolean tombstone);

    Optional<ExternalRecordMapping> findByTenantIdAndConnectorTypeAndLocalTypeAndLocalId(
            Long tenantId, String connectorType, String localType, Long localId);
}
