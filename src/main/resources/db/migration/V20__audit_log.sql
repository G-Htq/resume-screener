-- ======================================================================
-- V20 安全改造：操作审计日志表（文档第 8 节）
--
-- 目标：
--   下载、导出、解密、批量查询、状态纠错和同步重放全部审计。
--
-- 设计：
--   - append-only：审计日志只增不改不删
--   - 租户隔离：tenant_id 自动注入
--   - 索引：覆盖租户+操作类型、租户+操作人、租户+目标对象、时间范围
-- ======================================================================

CREATE TABLE IF NOT EXISTS audit_log (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT,
    operation       VARCHAR(32) NOT NULL,                  -- DOWNLOAD/EXPORT/DECRYPT/BATCH_QUERY/STATE_CORRECTION/SYNC_REPLAY/SECRET_ACCESS/SECRET_UPDATE/LOGIN/LOGOUT/DATA_RANGE_CHANGE/OTHER
    result          VARCHAR(16) NOT NULL,                  -- SUCCESS / FAILURE
    operator_id     BIGINT,                                -- sys_user.id
    operator_name   VARCHAR(100),                          -- 冗余存储便于审计展示
    operator_ip     VARCHAR(64),
    target_type     VARCHAR(50),                           -- RESUME / CANDIDATE / OFFER / SECRET 等
    target_id       BIGINT,
    target_desc     VARCHAR(500),                          -- 文件名/姓名等可读描述
    business_id     BIGINT,                                -- 关联业务 ID
    business_type   VARCHAR(50),                           -- CANDIDATE_POSITION / SCREENING_RESULT 等
    params          TEXT,                                  -- JSON 字符串（已脱敏）
    error_message   VARCHAR(1000),
    trace_id        VARCHAR(64),
    user_agent      VARCHAR(500),
    created_at      TIMESTAMP NOT NULL,
    updated_at      TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_audit_tenant_op      ON audit_log (tenant_id, operation);
CREATE INDEX IF NOT EXISTS idx_audit_tenant_user    ON audit_log (tenant_id, operator_id);
CREATE INDEX IF NOT EXISTS idx_audit_target         ON audit_log (tenant_id, target_type, target_id);
CREATE INDEX IF NOT EXISTS idx_audit_business       ON audit_log (tenant_id, business_type, business_id);
CREATE INDEX IF NOT EXISTS idx_audit_created        ON audit_log (created_at);

COMMENT ON TABLE  audit_log IS '操作审计日志：append-only，记录下载/导出/解密/批量查询/状态纠错/同步重放/密钥操作等';
COMMENT ON COLUMN audit_log.operation IS 'DOWNLOAD/EXPORT/DECRYPT/BATCH_QUERY/STATE_CORRECTION/SYNC_REPLAY/SECRET_ACCESS/SECRET_UPDATE/LOGIN/LOGOUT/DATA_RANGE_CHANGE/OTHER';
COMMENT ON COLUMN audit_log.params IS '操作参数 JSON（已脱敏，不包含密钥/密码原值）';
