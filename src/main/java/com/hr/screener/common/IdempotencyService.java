package com.hr.screener.common;

import com.hr.screener.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 幂等记录服务 — 实现文档第 9 节原则 2：
 * "所有写接口使用 Idempotency-Key 或业务唯一键"。
 *
 * <p>核心职责：
 * <ul>
 *   <li>{@link #findExisting}：查询是否已有相同 key 的记录，命中返回首次响应；</li>
 *   <li>{@link #saveResponse}：业务方法执行后，将响应落库；</li>
 *   <li>{@link #cleanupExpired}：定时清理过期记录，避免表无限增长。</li>
 * </ul>
 *
 * <p>所有写操作均使用 REQUIRES_NEW 独立事务，避免业务事务回滚连带幂等记录丢失。
 */
@Slf4j
@Service
public class IdempotencyService {

    private final IdempotencyRecordRepository repository;

    public IdempotencyService(IdempotencyRecordRepository repository) {
        this.repository = repository;
    }

    /**
     * 查询已存在的幂等记录。命中且未过期时返回记录，由拦截器返回首次响应。
     */
    public Optional<IdempotencyRecord> findExisting(String idempotencyKey) {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            return Optional.empty();
        }
        return repository.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey)
                .filter(record -> record.getExpiresAt() != null
                        && record.getExpiresAt().isAfter(LocalDateTime.now()));
    }

    /**
     * 业务方法执行后，将响应落库。
     * 并发情况下，唯一约束冲突时返回已存在的记录（兜底幂等）。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public IdempotencyRecord saveResponse(String idempotencyKey,
                                            String requestMethod,
                                            String requestPath,
                                            String requestHash,
                                            int responseStatus,
                                            String responseBody,
                                            String responseHeaders,
                                            long ttlSeconds) {
        Long tenantId = TenantContext.getTenantId();
        Optional<IdempotencyRecord> existing = repository
                .findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }

        IdempotencyRecord record = new IdempotencyRecord();
        record.setIdempotencyKey(idempotencyKey);
        record.setRequestMethod(requestMethod);
        record.setRequestPath(requestPath);
        record.setRequestHash(requestHash);
        record.setResponseStatus(responseStatus);
        record.setResponseBody(responseBody);
        record.setResponseHeaders(responseHeaders);
        record.setExpiresAt(LocalDateTime.now().plusSeconds(ttlSeconds));

        try {
            return repository.save(record);
        } catch (DataIntegrityViolationException e) {
            // 并发情况下唯一约束兜底，返回已存在记录
            return repository.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey)
                    .orElseThrow(() -> e);
        }
    }

    /**
     * 清理过期幂等记录。由定时任务调用。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int cleanupExpired() {
        int deleted = repository.deleteExpired(LocalDateTime.now());
        if (deleted > 0) {
            log.info("Idempotency 清理过期记录: count={}", deleted);
        }
        return deleted;
    }
}
