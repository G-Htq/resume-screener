-- ======================================================================
-- V21 API 改造原则 5：Webhook Inbox 持久化表
--
-- 目标：外部回调先验签和入 Inbox，再异步执行业务。
--   - 简道云/钉钉等外部 Webhook 收到后立即 200，事件落入此表
--   - 异步消费者轮询 PENDING 记录，处理后置 SUCCESS/FAILED/DEAD
--   - 失败重试次数超阈值后置 DEAD，由人工重放
--
-- 设计：
--   - 唯一约束 (source, external_event_id)：防同一外部事件重复入库（幂等）
--   - 租户隔离：tenant_id 自动注入
--   - 索引：覆盖状态查询、租户+来源查询、时间排序
-- ======================================================================

CREATE TABLE IF NOT EXISTS webhook_inbox (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT,
    source              VARCHAR(32)  NOT NULL,               -- JDY / DINGTALK / OTHER
    external_event_id   VARCHAR(128) NOT NULL,               -- 外部事件唯一 ID（简道云 data_id / 钉钉 msg_id）
    event_type          VARCHAR(64),                          -- add_data / update_data / employee_change 等
    payload             TEXT        NOT NULL,                -- 原始 webhook body（验签后的）
    signature           VARCHAR(256),                         -- 已验签的签名值（用于审计追溯）
    status              VARCHAR(16) NOT NULL DEFAULT 'PENDING', -- PENDING / PROCESSING / SUCCESS / FAILED / DEAD
    attempt_count       INTEGER     NOT NULL DEFAULT 0,
    max_attempts        INTEGER     NOT NULL DEFAULT 5,
    last_error          VARCHAR(1000),
    last_attempt_at     TIMESTAMP,
    processed_at        TIMESTAMP,
    trace_id            VARCHAR(64),                          -- 处理时的 traceId，便于日志关联
    created_at          TIMESTAMP    NOT NULL,
    updated_at          TIMESTAMP    NOT NULL,
    CONSTRAINT uk_webhook_inbox_source_event UNIQUE (source, external_event_id)
);

CREATE INDEX IF NOT EXISTS idx_webhook_inbox_tenant_source  ON webhook_inbox (tenant_id, source);
CREATE INDEX IF NOT EXISTS idx_webhook_inbox_status         ON webhook_inbox (status, last_attempt_at);
CREATE INDEX IF NOT EXISTS idx_webhook_inbox_created        ON webhook_inbox (created_at);

COMMENT ON TABLE  webhook_inbox         IS 'Webhook Inbox：外部回调先持久化，再异步消费，保证事件不丢';
COMMENT ON COLUMN webhook_inbox.source  IS 'JDY / DINGTALK / OTHER';
COMMENT ON COLUMN webhook_inbox.status  IS 'PENDING / PROCESSING / SUCCESS / FAILED / DEAD';
