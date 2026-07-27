package com.hr.screener.candidate;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface EducationRepository extends JpaRepository<Education, Long> {

    List<Education> findByTenantIdAndResumeV2IdOrderBySortOrderAsc(Long tenantId, Long resumeV2Id);

    List<Education> findByTenantIdAndResumeV2IdAndIsHighest(Long tenantId, Long resumeV2Id, Boolean isHighest);
}
