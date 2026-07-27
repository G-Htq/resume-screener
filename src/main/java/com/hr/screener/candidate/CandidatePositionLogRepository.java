package com.hr.screener.candidate;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CandidatePositionLogRepository extends JpaRepository<CandidatePositionLog, Long> {

    List<CandidatePositionLog> findByTenantIdAndCandidatePositionIdOrderByOperatedAtAsc(
            Long tenantId, Long candidatePositionId);
}
