package com.hr.screener.metadata;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FieldDefinitionRepository extends JpaRepository<FieldDefinition, Long> {

    Optional<FieldDefinition> findByIdAndTenantId(Long id, Long tenantId);

    List<FieldDefinition> findByTenantIdAndObjectType(Long tenantId, String objectType);

    List<FieldDefinition> findByTenantIdAndObjectTypeAndStatus(Long tenantId, String objectType, String status);

    List<FieldDefinition> findByTenantIdAndStatus(Long tenantId, String status);

    Optional<FieldDefinition> findByTenantIdAndObjectTypeAndFieldCode(Long tenantId, String objectType, String fieldCode);

    List<FieldDefinition> findByTenantId(Long tenantId);
}
