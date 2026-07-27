package com.hr.screener.screening;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ScreeningReviewRepository extends JpaRepository<ScreeningReview, Long> {

    List<ScreeningReview> findByTenantIdAndResultV2Id(Long tenantId, Long resultV2Id);

    List<ScreeningReview> findByTenantIdAndReviewerId(Long tenantId, Long reviewerId);
}
