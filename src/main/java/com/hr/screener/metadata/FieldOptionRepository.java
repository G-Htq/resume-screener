package com.hr.screener.metadata;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FieldOptionRepository extends JpaRepository<FieldOption, Long> {

    Optional<FieldOption> findByIdAndTenantId(Long id, Long tenantId);

    List<FieldOption> findByTenantIdAndFieldIdOrderBySortOrderAsc(Long tenantId, Long fieldId);

    List<FieldOption> findByTenantIdAndFieldIdAndIsActiveTrueOrderBySortOrderAsc(Long tenantId, Long fieldId);

    Optional<FieldOption> findByTenantIdAndFieldIdAndOptionCode(Long tenantId, Long fieldId, String optionCode);
}
