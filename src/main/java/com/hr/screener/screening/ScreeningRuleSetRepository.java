package com.hr.screener.screening;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ScreeningRuleSetRepository extends JpaRepository<ScreeningRuleSet, Long> {

    Optional<ScreeningRuleSet> findByIdAndTenantId(Long id, Long tenantId);

    List<ScreeningRuleSet> findByTenantIdAndPositionIdOrderByVersionDesc(Long tenantId, Long positionId);

    List<ScreeningRuleSet> findByTenantIdAndPositionIdAndStatusOrderByVersionDesc(
            Long tenantId, Long positionId, String status);

    /** 通用规则（position_id 为 null） */
    List<ScreeningRuleSet> findByTenantIdAndPositionIdIsNullAndStatusOrderByVersionDesc(
            Long tenantId, String status);

    @Query("SELECT MAX(r.version) FROM ScreeningRuleSet r WHERE r.tenantId = :tenantId AND r.positionId = :positionId")
    Integer findMaxVersionByTenantAndPosition(@Param("tenantId") Long tenantId,
                                              @Param("positionId") Long positionId);

    @Query("SELECT MAX(r.version) FROM ScreeningRuleSet r WHERE r.tenantId = :tenantId AND r.positionId IS NULL")
    Integer findMaxVersionForGeneric(@Param("tenantId") Long tenantId);

    /** 当前生效的已发布规则（同岗位取最大版本） */
    @Query("SELECT r FROM ScreeningRuleSet r WHERE r.tenantId = :tenantId " +
           "AND r.positionId = :positionId AND r.status = 'PUBLISHED' " +
           "ORDER BY r.version DESC LIMIT 1")
    Optional<ScreeningRuleSet> findActivePublishedByPosition(
            @Param("tenantId") Long tenantId, @Param("positionId") Long positionId);
}
