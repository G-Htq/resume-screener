package com.hr.screener.common;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.Optional;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, Long> {

    /**
     * 按租户 + key 查询幂等记录。
     */
    Optional<IdempotencyRecord> findByTenantIdAndIdempotencyKey(Long tenantId, String idempotencyKey);

    /**
     * 清理过期记录。返回删除行数。
     */
    @Modifying
    @Query("DELETE FROM IdempotencyRecord i WHERE i.expiresAt < :now")
    int deleteExpired(LocalDateTime now);
}
