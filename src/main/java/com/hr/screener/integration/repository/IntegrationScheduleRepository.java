package com.hr.screener.integration.repository;

import com.hr.screener.integration.model.IntegrationSchedule;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface IntegrationScheduleRepository extends JpaRepository<IntegrationSchedule, Long> {

    Optional<IntegrationSchedule> findByTenantIdAndConnectorTypeAndTaskType(
            Long tenantId, String connectorType, String taskType);

    List<IntegrationSchedule> findByConnectorTypeAndTaskType(String connectorType, String taskType);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select s from IntegrationSchedule s
            where s.enabled = true
              and s.nextRunAt is not null
              and s.nextRunAt <= :now
              and (s.lockedUntil is null or s.lockedUntil <= :now)
            order by s.nextRunAt asc
            """)
    List<IntegrationSchedule> findDue(@Param("now") LocalDateTime now, Pageable pageable);
}
