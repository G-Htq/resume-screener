package com.hr.screener.integration.repository;

import com.hr.screener.integration.model.IntegrationCursor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface IntegrationCursorRepository extends JpaRepository<IntegrationCursor, Long> {
    Optional<IntegrationCursor> findByTenantIdAndConnectorTypeAndObjectType(
            Long tenantId, String connectorType, String objectType);
}
