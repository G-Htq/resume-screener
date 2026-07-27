package com.hr.screener.offer;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OnboardingRepository extends JpaRepository<Onboarding, Long> {

    Optional<Onboarding> findByIdAndTenantId(Long id, Long tenantId);

    Optional<Onboarding> findByTenantIdAndOfferId(Long tenantId, Long offerId);

    List<Onboarding> findByTenantIdAndCandidatePositionId(Long tenantId, Long candidatePositionId);

    List<Onboarding> findByTenantIdAndStatus(Long tenantId, String status);

    List<Onboarding> findByTenantId(Long tenantId);
}
