-- V16: 面试协同模块（E07）
-- 目的：
--   1. 扩展 hr_interview 表：补 candidate_position_id、round_no、interview_type、meeting_link、
--      duration_minutes、cancelled_reason/at、version、lifecycle_status、created_by。
--   2. 引入 hr_interview_participant：多面试官 + 角色 + 评价提交状态。
--   3. 引入 hr_interview_evaluation：append-only 评价，幂等键 (tenant_id, interview_id, participant_id)。
--   4. 引入 hr_interview_change_log：改期/取消 append-only，便于审计。
-- 完成标准：改期/取消/评价幂等。
-- 原则：只增不删；旧字段保留。

-- ======================================================================
-- 1. 扩展 hr_interview 表
-- ======================================================================
ALTER TABLE hr_interview ADD COLUMN IF NOT EXISTS candidate_position_id BIGINT;
ALTER TABLE hr_interview ADD COLUMN IF NOT EXISTS request_id BIGINT;
ALTER TABLE hr_interview ADD COLUMN IF NOT EXISTS posting_id BIGINT;
ALTER TABLE hr_interview ADD COLUMN IF NOT EXISTS position_id BIGINT;
-- 整数轮次（1=一面, 2=二面...），与字符串 interview_round 并存
ALTER TABLE hr_interview ADD COLUMN IF NOT EXISTS round_no INTEGER DEFAULT 1;
-- 面试类型：ONSITE / VIDEO / PHONE
ALTER TABLE hr_interview ADD COLUMN IF NOT EXISTS interview_type VARCHAR(20) DEFAULT 'ONSITE';
ALTER TABLE hr_interview ADD COLUMN IF NOT EXISTS meeting_link VARCHAR(500);
ALTER TABLE hr_interview ADD COLUMN IF NOT EXISTS duration_minutes INTEGER DEFAULT 60;
-- 取消原因与时间
ALTER TABLE hr_interview ADD COLUMN IF NOT EXISTS cancelled_reason VARCHAR(500);
ALTER TABLE hr_interview ADD COLUMN IF NOT EXISTS cancelled_at TIMESTAMP;
ALTER TABLE hr_interview ADD COLUMN IF NOT EXISTS cancelled_by BIGINT;
-- 乐观锁与生命周期
ALTER TABLE hr_interview ADD COLUMN IF NOT EXISTS version INTEGER NOT NULL DEFAULT 0;
ALTER TABLE hr_interview ADD COLUMN IF NOT EXISTS lifecycle_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE hr_interview ADD COLUMN IF NOT EXISTS created_by BIGINT;

CREATE INDEX IF NOT EXISTS idx_interview_tenant ON hr_interview(tenant_id);
CREATE INDEX IF NOT EXISTS idx_interview_candidate_pos
    ON hr_interview(tenant_id, candidate_position_id);
CREATE INDEX IF NOT EXISTS idx_interview_status
    ON hr_interview(tenant_id, status);

-- ======================================================================
-- 2. hr_interview_participant —— 多面试官
--    一个面试可有多位面试官，角色：PRIMARY / SECONDARY / OBSERVER
--    评价提交状态：PENDING / SUBMITTED
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_interview_participant (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    interview_id      BIGINT NOT NULL,
    -- 面试官用户 ID（系统内）
    interviewer_id    BIGINT NOT NULL,
    interviewer_name  VARCHAR(100),
    -- 角色：PRIMARY / SECONDARY / OBSERVER
    role              VARCHAR(20) NOT NULL DEFAULT 'SECONDARY',
    -- 评价提交状态：PENDING / SUBMITTED
    evaluation_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    -- 钉钉待办 ID（创建后回填，便于回调更新）
    dingtalk_todo_id  VARCHAR(100),
    -- 是否确认参加：null=未确认 / true=确认 / false=拒绝
    confirmed         BOOLEAN,
    confirmed_at      TIMESTAMP,
    -- 乐观锁与生命周期
    version           INTEGER NOT NULL DEFAULT 0,
    lifecycle_status  VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW(),
    -- 同一面试同一面试官唯一
    UNIQUE(tenant_id, interview_id, interviewer_id)
);
CREATE INDEX IF NOT EXISTS idx_interview_part_tenant
    ON hr_interview_participant(tenant_id);
CREATE INDEX IF NOT EXISTS idx_interview_part_interview
    ON hr_interview_participant(tenant_id, interview_id);
CREATE INDEX IF NOT EXISTS idx_interview_part_interviewer
    ON hr_interview_participant(tenant_id, interviewer_id);

-- ======================================================================
-- 3. hr_interview_evaluation —— 面试评价（append-only + 幂等）
--    幂等键：(tenant_id, interview_id, participant_id)
--    同一面试官对同一面试重复提交则 update（保留最新一条；历史变更可查 change_log）。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_interview_evaluation (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    interview_id      BIGINT NOT NULL,
    participant_id    BIGINT NOT NULL,
    evaluator_id      BIGINT NOT NULL,
    -- 评价决策：PASS / FAIL / PENDING
    decision          VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    -- 评分 0-100
    score             INTEGER,
    -- 分项评分（JSON）
    dimension_scores  TEXT,
    -- 评价内容
    comment           TEXT,
    -- 优势与风险
    strengths         VARCHAR(2000),
    concerns          VARCHAR(2000),
    -- 提交时间
    submitted_at      TIMESTAMP NOT NULL DEFAULT NOW(),
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, interview_id, participant_id)
);
CREATE INDEX IF NOT EXISTS idx_interview_eval_tenant
    ON hr_interview_evaluation(tenant_id);
CREATE INDEX IF NOT EXISTS idx_interview_eval_interview
    ON hr_interview_evaluation(tenant_id, interview_id);
CREATE INDEX IF NOT EXISTS idx_interview_eval_evaluator
    ON hr_interview_evaluation(tenant_id, evaluator_id);

-- ======================================================================
-- 4. hr_interview_change_log —— 改期/取消 append-only
--    用于审计：每次改期或取消追加一条记录。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_interview_change_log (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    interview_id      BIGINT NOT NULL,
    -- 动作：SCHEDULE / RESCHEDULE / CANCEL / REOPEN
    action            VARCHAR(20) NOT NULL,
    -- 变更前后的时间
    from_time         TIMESTAMP,
    to_time           TIMESTAMP,
    -- 变更前后的地点
    from_location     VARCHAR(500),
    to_location       VARCHAR(500),
    -- 原因
    reason            VARCHAR(500),
    operated_by       BIGINT NOT NULL,
    operated_at       TIMESTAMP NOT NULL DEFAULT NOW(),
    created_at        TIMESTAMP DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_interview_log_tenant
    ON hr_interview_change_log(tenant_id, interview_id);
