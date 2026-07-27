package com.hr.screener.recruitment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PlanRequestLinkRepository extends JpaRepository<PlanRequestLink, Long> {

    Optional<PlanRequestLink> findByTenantIdAndRequestId(Long tenantId, Long requestId);

    List<PlanRequestLink> findByTenantIdAndPlanId(Long tenantId, Long planId);

    boolean existsByTenantIdAndRequestId(Long tenantId, Long requestId);
}
