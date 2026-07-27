package com.hr.screener.analytics;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface SyncHealthRepository extends JpaRepository<SyncHealth, Long> {

    List<SyncHealth> findByTenantIdOrderByCreatedAtDesc(Long tenantId);

    List<SyncHealth> findByTenantIdAndConnectorTypeOrderByCreatedAtDesc(Long tenantId, String connectorType);

    List<SyncHealth> findByTenantIdAndStatusOrderByCreatedAtDesc(Long tenantId, String status);

    List<SyncHealth> findByTenantIdAndCreatedAtAfterOrderByCreatedAtDesc(Long tenantId, LocalDateTime after);

    List<SyncHealth> findByTenantIdAndConnectorTypeAndCreatedAtAfterOrderByCreatedAtDesc(
            Long tenantId, String connectorType, LocalDateTime after);

    /** 按连接器聚合成功率：成功数 / 总数 */
    @Query("SELECT s.connectorType, " +
            "COUNT(s), " +
            "SUM(CASE WHEN s.status = 'SUCCESS' THEN 1 ELSE 0 END), " +
            "MAX(s.createdAt) " +
            "FROM SyncHealth s " +
            "WHERE s.tenantId = :tenantId " +
            "AND s.createdAt >= :after " +
            "GROUP BY s.connectorType ORDER BY s.connectorType")
    List<Object[]> aggregateByConnector(@Param("tenantId") Long tenantId,
                                        @Param("after") LocalDateTime after);

    /** 最近一次同步状态 */
    @Query("SELECT s FROM SyncHealth s " +
            "WHERE s.tenantId = :tenantId " +
            "AND s.connectorType = :connectorType " +
            "ORDER BY s.createdAt DESC LIMIT 1")
    SyncHealth findLatestByConnector(@Param("tenantId") Long tenantId,
                                     @Param("connectorType") String connectorType);
}
