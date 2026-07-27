package com.hr.screener.audit;

import com.hr.screener.tenant.TenantContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    /**
     * 按租户查询审计日志（分页，按时间倒序）。
     */
    Page<AuditLog> findByTenantIdOrderByCreatedAtDesc(Long tenantId, Pageable pageable);

    /**
     * 按租户 + 操作类型查询。
     */
    Page<AuditLog> findByTenantIdAndOperationOrderByCreatedAtDesc(
            Long tenantId, AuditLog.OperationType operation, Pageable pageable);

    /**
     * 按租户 + 操作人查询。
     */
    Page<AuditLog> findByTenantIdAndOperatorIdOrderByCreatedAtDesc(
            Long tenantId, Long operatorId, Pageable pageable);

    /**
     * 按目标对象查询（如某候选人/简历的所有操作记录）。
     */
    List<AuditLog> findByTenantIdAndTargetTypeAndTargetIdOrderByCreatedAtDesc(
            Long tenantId, String targetType, Long targetId);

    /**
     * 按业务对象查询。
     */
    List<AuditLog> findByTenantIdAndBusinessTypeAndBusinessIdOrderByCreatedAtDesc(
            Long tenantId, String businessType, Long businessId);

    /**
     * 按时间范围 + 操作类型查询（用于报表/告警）。
     */
    @Query("SELECT a FROM AuditLog a WHERE a.tenantId = :tenantId " +
            "AND a.operation = :operation " +
            "AND a.createdAt BETWEEN :start AND :end " +
            "ORDER BY a.createdAt DESC")
    List<AuditLog> findByTenantAndOperationAndTimeRange(
            @Param("tenantId") Long tenantId,
            @Param("operation") AuditLog.OperationType operation,
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);

    /**
     * 统计某操作在时间窗口内的次数（用于异常检测）。
     */
    long countByTenantIdAndOperationAndCreatedAtAfter(
            Long tenantId, AuditLog.OperationType operation, LocalDateTime after);
}
