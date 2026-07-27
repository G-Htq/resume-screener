package com.hr.screener.repository;

import com.hr.screener.entity.RecruitmentPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RecruitmentPlanRepository extends JpaRepository<RecruitmentPlan, Long> {
    List<RecruitmentPlan> findByTenantIdAndYear(Long tenantId, Integer year);
    List<RecruitmentPlan> findByTenantIdAndStatus(Long tenantId, String status);
    List<RecruitmentPlan> findByTenantId(Long tenantId);
    Optional<RecruitmentPlan> findByIdAndTenantId(Long id, Long tenantId);
    List<RecruitmentPlan> findByTenantIdAndLifecycleStatus(Long tenantId, String lifecycleStatus);
    Optional<RecruitmentPlan> findByTenantIdAndPlanNo(Long tenantId, String planNo);
    boolean existsByTenantIdAndPlanNo(Long tenantId, String planNo);
}
