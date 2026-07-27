package com.hr.screener.candidate;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CandidatePositionRepository extends JpaRepository<CandidatePosition, Long> {

    Optional<CandidatePosition> findByIdAndTenantId(Long id, Long tenantId);

    List<CandidatePosition> findByTenantIdAndCandidateId(Long tenantId, Long candidateId);

    List<CandidatePosition> findByTenantIdAndRequestId(Long tenantId, Long requestId);

    List<CandidatePosition> findByTenantIdAndPostingId(Long tenantId, Long postingId);

    Optional<CandidatePosition> findByTenantIdAndCandidateIdAndRequestId(
            Long tenantId, Long candidateId, Long requestId);

    List<CandidatePosition> findByTenantIdAndStage(Long tenantId, String stage);

    List<CandidatePosition> findByTenantIdAndIsRejectedAndLifecycleStatus(
            Long tenantId, Boolean isRejected, String lifecycleStatus);

    List<CandidatePosition> findByTenantIdAndLifecycleStatus(Long tenantId, String lifecycleStatus);

    boolean existsByTenantIdAndCandidateIdAndRequestId(
            Long tenantId, Long candidateId, Long requestId);

    // ===== 驾驶舱指标统计 =====

    long countByTenantIdAndStage(Long tenantId, String stage);

    long countByTenantIdAndStageAndLifecycleStatus(Long tenantId, String stage, String lifecycleStatus);

    long countByTenantIdAndIsRejectedAndLifecycleStatus(Long tenantId, Boolean isRejected, String lifecycleStatus);

    long countByTenantIdAndLifecycleStatus(Long tenantId, String lifecycleStatus);

    long countByTenantIdAndHiredAtNotNull(Long tenantId);

    long countByTenantIdAndHiredAtBetween(Long tenantId, java.time.LocalDateTime start, java.time.LocalDateTime end);
}
