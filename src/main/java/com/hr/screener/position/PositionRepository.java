package com.hr.screener.position;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PositionRepository extends JpaRepository<Position, Long> {

    Optional<Position> findByIdAndTenantId(Long id, Long tenantId);

    Optional<Position> findByTenantIdAndPositionCode(Long tenantId, String positionCode);

    List<Position> findByTenantIdAndLifecycleStatusOrderByPositionCodeAsc(Long tenantId, String lifecycleStatus);

    List<Position> findByTenantIdAndJobFamilyAndLifecycleStatus(Long tenantId, String jobFamily, String lifecycleStatus);

    boolean existsByTenantIdAndPositionCode(Long tenantId, String positionCode);
}
