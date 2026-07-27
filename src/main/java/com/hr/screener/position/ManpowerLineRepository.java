package com.hr.screener.position;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ManpowerLineRepository extends JpaRepository<ManpowerLine, Long> {

    Optional<ManpowerLine> findByIdAndTenantId(Long id, Long tenantId);

    List<ManpowerLine> findByTenantIdAndPlanIdAndLifecycleStatus(
            Long tenantId, Long planId, String lifecycleStatus);

    List<ManpowerLine> findByTenantIdAndPlanId(Long tenantId, Long planId);

    List<ManpowerLine> findByTenantIdAndDepartmentIdAndLifecycleStatus(
            Long tenantId, Long departmentId, String lifecycleStatus);

    /**
     * 按 (plan, department, position, employmentType) 查找编制行。
     * position_id 可空时，使用 IS NULL 兼容匹配（H2/PostgreSQL 行为一致）。
     */
    @Query("SELECT l FROM ManpowerLine l WHERE l.tenantId = :tenantId " +
           "AND l.planId = :planId " +
           "AND l.departmentId = :departmentId " +
           "AND ((:positionId IS NULL AND l.positionId IS NULL) OR l.positionId = :positionId) " +
           "AND l.employmentType = :employmentType")
    Optional<ManpowerLine> findLine(@Param("tenantId") Long tenantId,
                                    @Param("planId") Long planId,
                                    @Param("departmentId") Long departmentId,
                                    @Param("positionId") Long positionId,
                                    @Param("employmentType") String employmentType);
}
