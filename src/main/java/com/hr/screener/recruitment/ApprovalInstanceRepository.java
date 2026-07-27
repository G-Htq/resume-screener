package com.hr.screener.recruitment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ApprovalInstanceRepository extends JpaRepository<ApprovalInstance, Long> {

    Optional<ApprovalInstance> findByIdAndTenantId(Long id, Long tenantId);

    List<ApprovalInstance> findByTenantIdAndBusinessTypeAndBusinessId(
            Long tenantId, String businessType, Long businessId);

    Optional<ApprovalInstance> findByTenantIdAndExternalApprovalId(Long tenantId, String externalApprovalId);

    List<ApprovalInstance> findByTenantIdAndStatus(Long tenantId, String status);
}
