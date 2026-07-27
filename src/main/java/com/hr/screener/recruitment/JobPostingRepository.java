package com.hr.screener.recruitment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface JobPostingRepository extends JpaRepository<JobPosting, Long> {

    Optional<JobPosting> findByIdAndTenantId(Long id, Long tenantId);

    Optional<JobPosting> findByTenantIdAndPostingCode(Long tenantId, String postingCode);

    List<JobPosting> findByTenantId(Long tenantId);

    List<JobPosting> findByTenantIdAndPlanId(Long tenantId, Long planId);

    List<JobPosting> findByTenantIdAndStatus(Long tenantId, String status);

    List<JobPosting> findByTenantIdAndPlanIdAndStatus(Long tenantId, Long planId, String status);

    boolean existsByTenantIdAndPostingCode(Long tenantId, String postingCode);
}
