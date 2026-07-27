package com.hr.screener.recruitment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RecruitmentRequestRepository extends JpaRepository<RecruitmentRequest, Long> {

    Optional<RecruitmentRequest> findByIdAndTenantId(Long id, Long tenantId);

    Optional<RecruitmentRequest> findByTenantIdAndRequestCode(Long tenantId, String requestCode);

    List<RecruitmentRequest> findByTenantId(Long tenantId);

    List<RecruitmentRequest> findByTenantIdAndStatus(Long tenantId, String status);

    List<RecruitmentRequest> findByTenantIdAndDepartmentId(Long tenantId, Long departmentId);

    List<RecruitmentRequest> findByTenantIdAndDepartmentIdAndStatus(
            Long tenantId, Long departmentId, String status);

    List<RecruitmentRequest> findByTenantIdAndPositionId(Long tenantId, Long positionId);

    List<RecruitmentRequest> findByTenantIdAndManpowerPlanId(Long tenantId, Long manpowerPlanId);

    boolean existsByTenantIdAndRequestCode(Long tenantId, String requestCode);

    // ===== 驾驶舱指标统计 =====
    long countByTenantIdAndStatus(Long tenantId, String status);
}
