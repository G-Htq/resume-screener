-- ======================================================================
-- V22 API 改造原则 2：Idempotency-Key 幂等记录表
--
-- 目标：所有写接口使用 Idempotency-Key 或业务唯一键，相同 key 重复请求返回首次结果。
--
-- 设计：
--   - 唯一约束 (tenant_id, idempotency_key)：防止同一租户重复写入
--   - 响应体持久化：保证重复请求返回与首次完全一致
--   - TTL 24 小时：定时清理过期记录，避免表无限增长
--   - 索引：覆盖租户+key 查询、过期清理
-- ======================================================================

CREATE TABLE IF NOT EXISTS idempotency_record (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT,
    idempotency_key     VARCHAR(128) NOT NULL,
    request_method      VARCHAR(10) NOT NULL,
    request_path        VARCHAR(500) NOT NULL,
    request_hash        VARCHAR(128),                          -- 请求体 SHA-256 摘要（前 N 位），防止 key 复用
    response_status     INTEGER,
    response_body       TEXT,                                  -- 首次响应体（JSON 序列化）
    response_headers    TEXT,                                  -- 关键响应头 JSON（如 Location）
    expires_at          TIMESTAMP   NOT NULL,
    created_at          TIMESTAMP   NOT NULL,
    updated_at          TIMESTAMP   NOT NULL,
    CONSTRAINT uk_idempotency_tenant_key UNIQUE (tenant_id, idempotency_key)
);

CREATE INDEX IF NOT EXISTS idx_idempotency_expires ON idempotency_record (expires_at);
CREATE INDEX IF NOT EXISTS idx_idempotency_created ON idempotency_record (created_at);

COMMENT ON TABLE  idempotency_record              IS 'Idempotency-Key 幂等记录：相同 key 重复请求返回首次响应';
COMMENT ON COLUMN idempotency_record.idempotency_key IS '客户端生成的 UUID，每个写请求唯一';
COMMENT ON COLUMN idempotency_record.expires_at  IS '过期时间，默认 24 小时，过期后由清理任务删除';
