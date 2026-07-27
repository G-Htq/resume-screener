package com.hr.screener.repository;

import com.hr.screener.entity.ManpowerPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ManpowerPlanRepository extends JpaRepository<ManpowerPlan, Long> {
    List<ManpowerPlan> findByTenantIdAndYear(Long tenantId, Integer year);
    List<ManpowerPlan> findByTenantIdAndYearAndMonth(Long tenantId, Integer year, Integer month);
    List<ManpowerPlan> findByTenantIdAndDepartmentId(Long tenantId, Long departmentId);
    List<ManpowerPlan> findByTenantId(Long tenantId);
    Optional<ManpowerPlan> findByIdAndTenantId(Long id, Long tenantId);

    List<ManpowerPlan> findByTenantIdAndDepartmentIdAndStatusAndLifecycleStatus(
            Long tenantId, Long departmentId, String status, String lifecycleStatus);

    List<ManpowerPlan> findByTenantIdAndStatusAndLifecycleStatus(
            Long tenantId, String status, String lifecycleStatus);

    List<ManpowerPlan> findByTenantIdAndLifecycleStatusOrderByYearDescMonthDesc(
            Long tenantId, String lifecycleStatus);
}
