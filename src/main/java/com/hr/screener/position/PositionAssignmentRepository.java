package com.hr.screener.position;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PositionAssignmentRepository extends JpaRepository<PositionAssignment, Long> {

    Optional<PositionAssignment> findByIdAndTenantId(Long id, Long tenantId);

    Optional<PositionAssignment> findByTenantIdAndPositionIdAndDepartmentId(
            Long tenantId, Long positionId, Long departmentId);

    List<PositionAssignment> findByTenantIdAndPositionIdAndLifecycleStatus(
            Long tenantId, Long positionId, String lifecycleStatus);

    List<PositionAssignment> findByTenantIdAndDepartmentIdAndLifecycleStatus(
            Long tenantId, Long departmentId, String lifecycleStatus);

    List<PositionAssignment> findByTenantIdAndLifecycleStatus(Long tenantId, String lifecycleStatus);
}
