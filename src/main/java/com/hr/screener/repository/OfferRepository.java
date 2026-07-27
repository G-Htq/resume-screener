package com.hr.screener.repository;

import com.hr.screener.entity.Offer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OfferRepository extends JpaRepository<Offer, Long> {
    List<Offer> findByTenantIdAndOfferStatus(Long tenantId, String status);
    List<Offer> findByTenantIdAndInterviewId(Long tenantId, Long interviewId);
    List<Offer> findByTenantId(Long tenantId);
    Optional<Offer> findByIdAndTenantId(Long id, Long tenantId);

    // ===== V17 扩展查询 =====
    List<Offer> findByTenantIdAndCandidatePositionId(Long tenantId, Long candidatePositionId);
    List<Offer> findByTenantIdAndCandidatePositionIdAndOfferStatus(
            Long tenantId, Long candidatePositionId, String offerStatus);
    List<Offer> findByTenantIdAndApprovalInstanceId(Long tenantId, Long approvalInstanceId);

    // ===== 驾驶舱指标统计 =====
    long countByTenantIdAndOfferStatus(Long tenantId, String status);
}
