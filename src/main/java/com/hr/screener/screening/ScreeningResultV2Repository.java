package com.hr.screener.screening;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ScreeningResultV2Repository extends JpaRepository<ScreeningResultV2, Long> {

    Optional<ScreeningResultV2> findByIdAndTenantId(Long id, Long tenantId);

    /** 幂等查询：同简历 + 同岗位 + 同规则版本 */
    Optional<ScreeningResultV2> findByTenantIdAndResumeV2IdAndPositionIdAndRuleSetVersion(
            Long tenantId, Long resumeV2Id, Long positionId, Integer ruleSetVersion);

    List<ScreeningResultV2> findByTenantIdAndResumeV2Id(Long tenantId, Long resumeV2Id);

    List<ScreeningResultV2> findByTenantIdAndPositionId(Long tenantId, Long positionId);

    List<ScreeningResultV2> findByTenantIdAndCandidatePositionId(Long tenantId, Long candidatePositionId);

    List<ScreeningResultV2> findByTenantIdAndRuleSetId(Long tenantId, Long ruleSetId);

    List<ScreeningResultV2> findByTenantIdAndReviewStatus(Long tenantId, String reviewStatus);

    @Query("SELECT r FROM ScreeningResultV2 r WHERE r.tenantId = :tenantId " +
           "AND r.lifecycleStatus = 'ACTIVE' ORDER BY r.totalScore DESC")
    List<ScreeningResultV2> findTopByTenantIdOrderByTotalScoreDesc(@Param("tenantId") Long tenantId);

    /** 列出某岗位下分数 >= 阈值的结果（用于 SHORTLIST） */
    @Query("SELECT r FROM ScreeningResultV2 r WHERE r.tenantId = :tenantId " +
           "AND r.positionId = :positionId AND r.totalScore >= :minScore " +
           "AND r.lifecycleStatus = 'ACTIVE' ORDER BY r.totalScore DESC")
    List<ScreeningResultV2> findByTenantIdAndPositionIdWithMinScore(
            @Param("tenantId") Long tenantId,
            @Param("positionId") Long positionId,
            @Param("minScore") Integer minScore);
}
