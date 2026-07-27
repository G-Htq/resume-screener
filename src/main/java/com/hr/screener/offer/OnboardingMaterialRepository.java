package com.hr.screener.offer;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OnboardingMaterialRepository extends JpaRepository<OnboardingMaterial, Long> {

    Optional<OnboardingMaterial> findByIdAndTenantId(Long id, Long tenantId);

    List<OnboardingMaterial> findByTenantIdAndOnboardingId(Long tenantId, Long onboardingId);

    Optional<OnboardingMaterial> findByTenantIdAndOnboardingIdAndMaterialType(
            Long tenantId, Long onboardingId, String materialType);

    List<OnboardingMaterial> findByTenantIdAndOnboardingIdAndVerifyStatus(
            Long tenantId, Long onboardingId, String verifyStatus);
}
