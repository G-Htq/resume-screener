package com.hr.screener.candidate;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CandidateRepository extends JpaRepository<Candidate, Long> {

    Optional<Candidate> findByIdAndTenantId(Long id, Long tenantId);

    Optional<Candidate> findByTenantIdAndCandidateCode(Long tenantId, String candidateCode);

    List<Candidate> findByTenantId(Long tenantId);

    List<Candidate> findByTenantIdAndLifecycleStatus(Long tenantId, String lifecycleStatus);

    Optional<Candidate> findByTenantIdAndPhoneHash(Long tenantId, String phoneHash);

    Optional<Candidate> findByTenantIdAndEmailHash(Long tenantId, String emailHash);

    boolean existsByTenantIdAndCandidateCode(Long tenantId, String candidateCode);

    /** 姓名模糊查询 */
    List<Candidate> findByTenantIdAndFullNameContainingAndLifecycleStatus(
            Long tenantId, String keyword, String lifecycleStatus);
}
