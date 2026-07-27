package com.hr.screener.metadata;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FieldVersionRepository extends JpaRepository<FieldVersion, Long> {

    Optional<FieldVersion> findByIdAndTenantId(Long id, Long tenantId);

    List<FieldVersion> findByTenantIdAndFieldIdOrderByVersionDesc(Long tenantId, Long fieldId);

    Optional<FieldVersion> findByTenantIdAndFieldIdAndVersion(Long tenantId, Long fieldId, Integer version);

    Optional<FieldVersion> findTopByTenantIdAndFieldIdOrderByVersionDesc(Long tenantId, Long fieldId);

    /** 当前生效的已发布版本（published_at 非空，version 最大） */
    Optional<FieldVersion> findTopByTenantIdAndFieldIdAndPublishedAtIsNotNullOrderByVersionDesc(
            Long tenantId, Long fieldId);
}
