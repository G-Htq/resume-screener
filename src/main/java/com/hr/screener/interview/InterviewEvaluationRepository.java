package com.hr.screener.interview;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InterviewEvaluationRepository extends JpaRepository<InterviewEvaluation, Long> {

    Optional<InterviewEvaluation> findByIdAndTenantId(Long id, Long tenantId);

    /** 幂等查询：同 interview + 同 participant 仅一条 */
    Optional<InterviewEvaluation> findByTenantIdAndInterviewIdAndParticipantId(
            Long tenantId, Long interviewId, Long participantId);

    List<InterviewEvaluation> findByTenantIdAndInterviewId(Long tenantId, Long interviewId);

    List<InterviewEvaluation> findByTenantIdAndEvaluatorId(Long tenantId, Long evaluatorId);
}
