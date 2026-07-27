package com.hr.screener.interview;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InterviewParticipantRepository extends JpaRepository<InterviewParticipant, Long> {

    Optional<InterviewParticipant> findByIdAndTenantId(Long id, Long tenantId);

    List<InterviewParticipant> findByTenantIdAndInterviewId(Long tenantId, Long interviewId);

    Optional<InterviewParticipant> findByTenantIdAndInterviewIdAndInterviewerId(
            Long tenantId, Long interviewId, Long interviewerId);

    List<InterviewParticipant> findByTenantIdAndInterviewIdAndEvaluationStatus(
            Long tenantId, Long interviewId, String evaluationStatus);

    List<InterviewParticipant> findByTenantIdAndInterviewerId(Long tenantId, Long interviewerId);

    long countByTenantIdAndInterviewId(Long tenantId, Long interviewId);

    long countByTenantIdAndInterviewIdAndEvaluationStatus(
            Long tenantId, Long interviewId, String evaluationStatus);
}
