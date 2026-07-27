package com.hr.screener.integration.repository;

import com.hr.screener.integration.model.IntegrationSyncTask;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface IntegrationSyncTaskRepository extends JpaRepository<IntegrationSyncTask, Long> {
    List<IntegrationSyncTask> findByTenantIdOrderByCreatedAtDesc(Long tenantId);

    Optional<IntegrationSyncTask> findFirstByTenantIdAndConnectorTypeAndTaskTypeAndStatusInOrderByCreatedAtDesc(
            Long tenantId, String connectorType, String taskType, Collection<String> statuses);

    Optional<IntegrationSyncTask> findByIdAndTenantId(Long id, Long tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select t from IntegrationSyncTask t
            where t.connectorType = :connectorType
              and t.taskType = :taskType
              and (t.status = 'QUEUED'
                   or (t.status = 'RETRY_WAIT'
                       and (t.nextRetryAt is null or t.nextRetryAt <= :readyAt)))
            order by t.createdAt asc
            """)
    List<IntegrationSyncTask> findReadyForDispatch(
            @Param("connectorType") String connectorType,
            @Param("taskType") String taskType,
            @Param("readyAt") LocalDateTime readyAt,
            Pageable pageable);
}
