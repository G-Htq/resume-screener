package com.hr.screener.repository;

import com.hr.screener.entity.Interview;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InterviewRepository extends JpaRepository<Interview, Long> {
    List<Interview> findByTenantIdAndPlanId(Long tenantId, Long planId);
    List<Interview> findByTenantIdAndResumeId(Long tenantId, Long resumeId);
    List<Interview> findByTenantIdAndStatus(Long tenantId, String status);
    List<Interview> findByTenantId(Long tenantId);
    Optional<Interview> findByIdAndTenantId(Long id, Long tenantId);

    // ===== V16 扩展查询 =====
    List<Interview> findByTenantIdAndCandidatePositionId(Long tenantId, Long candidatePositionId);
    List<Interview> findByTenantIdAndCandidatePositionIdAndRoundNo(
            Long tenantId, Long candidatePositionId, Integer roundNo);
    List<Interview> findByTenantIdAndCandidatePositionIdOrderByRoundNoDesc(
            Long tenantId, Long candidatePositionId);
}
