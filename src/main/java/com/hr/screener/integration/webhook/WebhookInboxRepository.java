package com.hr.screener.integration.webhook;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface WebhookInboxRepository extends JpaRepository<WebhookInbox, Long> {

    /**
     * 按租户、来源、外部事件 ID 查询 — 用于幂等去重判断。
     */
    Optional<WebhookInbox> findByTenantIdAndSourceAndExternalEventId(
            Long tenantId, String source, String externalEventId);

    /**
     * 取 PENDING 状态的最早 N 条事件 — 异步消费者轮询使用。
     * 按创建时间升序，避免早期事件饥饿。
     */
    @Query("SELECT w FROM WebhookInbox w WHERE w.status = 'PENDING' " +
           "ORDER BY w.createdAt ASC LIMIT :limit")
    List<WebhookInbox> findPendingBatch(int limit);

    /**
     * 取 FAILED 状态、且未超过最大重试次数的事件 — 重试调度使用。
     */
    @Query("SELECT w FROM WebhookInbox w WHERE w.status = 'FAILED' " +
           "AND w.attemptCount < w.maxAttempts " +
           "ORDER BY w.lastAttemptAt ASC LIMIT :limit")
    List<WebhookInbox> findRetryableBatch(int limit);
}
