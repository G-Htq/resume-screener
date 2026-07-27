package com.hr.screener.metadata;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface FieldChangeLogRepository extends JpaRepository<FieldChangeLog, Long> {

    List<FieldChangeLog> findByTenantIdOrderByOperatedAtDesc(Long tenantId);

    List<FieldChangeLog> findByTenantIdAndFieldIdOrderByOperatedAtDesc(Long tenantId, Long fieldId);

    List<FieldChangeLog> findByTenantIdAndEntityTypeOrderByOperatedAtDesc(Long tenantId, String entityType);

    List<FieldChangeLog> findByTenantIdAndEntityTypeAndEntityIdOrderByOperatedAtDesc(
            Long tenantId, String entityType, Long entityId);
}
