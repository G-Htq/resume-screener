-- ======================================================================
-- V19 驾驶舱分析模块（E10）
--
-- 目标：
--   1. 指标事件 metric_event：原子事件流，业务发生后追加
--   2. 指标快照 metric_snapshot：按日/周/月聚合的周期性快照
--   3. 同步健康 sync_health：连接器同步任务的健康度快照
--
-- 完成标准：
--   - 指标与明细对账一致
--   - 漏斗、效率、编制、需求、Offer 指标可查询
--   - 同步健康度可定位到 traceId 与业务ID
--
-- 设计：
--   - metric_event 采用 append-only，幂等键 (tenant_id, event_key)
--   - metric_snapshot 幂等键 (tenant_id, snapshot_date, metric_code, dimension_key)
--   - sync_health 每次同步任务结束写入一条，保留历史
-- ======================================================================

-- 指标事件
CREATE TABLE IF NOT EXISTS metric_event (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    event_key         VARCHAR(200) NOT NULL,             -- 幂等键：业务唯一标识
    event_type        VARCHAR(50) NOT NULL,              -- CANDIDATE_APPLIED/STAGE_CHANGED/INTERVIEW_DONE/OFFER_SENT/ONBOARDED/SYNC_DONE 等
    metric_code       VARCHAR(50) NOT NULL,              -- 关联的指标码
    metric_value      DOUBLE PRECISION NOT NULL DEFAULT 1, -- 默认 1，事件计数
    dimension_key     VARCHAR(200),                      -- 维度键（如 department_id:3,position_id:5）
    dimension_value   VARCHAR(500),                      -- 维度值（可读串）
    business_id       BIGINT,                            -- 关联业务 ID（如 candidate_position_id）
    trace_id          VARCHAR(64),
    occurred_at       TIMESTAMP NOT NULL,                -- 业务发生时间
    created_at        TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, event_key)
);
CREATE INDEX IF NOT EXISTS idx_metric_event_tenant_type_time ON metric_event(tenant_id, event_type, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_metric_event_tenant_metric_time ON metric_event(tenant_id, metric_code, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_metric_event_tenant_dim_time ON metric_event(tenant_id, dimension_key, occurred_at DESC);

-- 指标快照
CREATE TABLE IF NOT EXISTS metric_snapshot (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    snapshot_date     DATE NOT NULL,                     -- 快照日期
    period_type       VARCHAR(20) NOT NULL DEFAULT 'DAILY', -- DAILY/WEEKLY/MONTHLY
    metric_code       VARCHAR(50) NOT NULL,              -- 指标码
    dimension_key     VARCHAR(200) NOT NULL DEFAULT 'ALL', -- 维度键，ALL 表示全局
    metric_value      DOUBLE PRECISION NOT NULL,         -- 指标值
    metric_count      INTEGER NOT NULL DEFAULT 0,        -- 样本数
    extra             TEXT,                              -- JSON 扩展（分位数等）
    created_at        TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, snapshot_date, period_type, metric_code, dimension_key)
);
CREATE INDEX IF NOT EXISTS idx_metric_snapshot_tenant_metric_date ON metric_snapshot(tenant_id, metric_code, snapshot_date DESC);
CREATE INDEX IF NOT EXISTS idx_metric_snapshot_tenant_date ON metric_snapshot(tenant_id, snapshot_date DESC);

-- 同步健康
CREATE TABLE IF NOT EXISTS sync_health (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    connector_type    VARCHAR(40) NOT NULL,              -- JDY/DINGTALK
    task_type         VARCHAR(50),                       -- 同步任务类型
    status            VARCHAR(30) NOT NULL,              -- SUCCESS/FAILED/TIMEOUT/STUCK
    started_at        TIMESTAMP,
    finished_at       TIMESTAMP,
    duration_ms       BIGINT,                            -- 耗时
    error_code        VARCHAR(80),
    error_message     VARCHAR(1000),
    trace_id          VARCHAR(64),
    task_id           BIGINT,                            -- 关联 integration_sync_task.id
    cursor_watermark  TIMESTAMP,                         -- 同步水位
    created_at        TIMESTAMP DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_sync_health_tenant_conn_time ON sync_health(tenant_id, connector_type, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_sync_health_tenant_status_time ON sync_health(tenant_id, status, created_at DESC);
