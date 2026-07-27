package com.hr.screener.interview;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface InterviewChangeLogRepository extends JpaRepository<InterviewChangeLog, Long> {

    List<InterviewChangeLog> findByTenantIdAndInterviewId(Long tenantId, Long interviewId);
}
