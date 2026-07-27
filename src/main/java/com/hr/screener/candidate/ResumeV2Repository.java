package com.hr.screener.candidate;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ResumeV2Repository extends JpaRepository<ResumeV2, Long> {

    Optional<ResumeV2> findByIdAndTenantId(Long id, Long tenantId);

    List<ResumeV2> findByTenantIdAndCandidateId(Long tenantId, Long candidateId);

    Optional<ResumeV2> findByTenantIdAndFileHash(Long tenantId, String fileHash);

    List<ResumeV2> findByTenantIdAndParseStatus(Long tenantId, String parseStatus);

    List<ResumeV2> findByTenantIdAndDedupStatus(Long tenantId, String dedupStatus);

    /** 查找同一候选人的简历版本数（用于版本号递增） */
    long countByTenantIdAndCandidateId(Long tenantId, Long candidateId);

    boolean existsByTenantIdAndFileHash(Long tenantId, String fileHash);
}
