package com.hr.screener.candidate;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface WorkExperienceRepository extends JpaRepository<WorkExperience, Long> {

    List<WorkExperience> findByTenantIdAndResumeV2IdOrderBySortOrderAsc(Long tenantId, Long resumeV2Id);

    List<WorkExperience> findByTenantIdAndResumeV2IdAndIsCurrent(Long tenantId, Long resumeV2Id, Boolean isCurrent);
}
