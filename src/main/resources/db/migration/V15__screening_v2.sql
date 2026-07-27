-- V15: 智能筛选模块（E06）
-- 目的：
--   1. 引入 hr_screening_result_v2：绑定规则版本快照、分项评分、证据/风险、人工复核状态。
--   2. 引入 hr_screening_review：人工复核记录（append-only），支持 CONFIRM/OVERRIDE/REJECT。
--   3. 保留旧 screening_results 表不动，通过 legacy_screening_result_id 双写过渡。
-- 完成标准：结果可复现（rule_set_id+rule_set_version+llm_request_hash）、人工可覆盖（review_status + review 记录）。
-- 原则：只增不删。

-- ======================================================================
-- 1. hr_screening_result_v2 —— 筛选结果（V2）
--    一条记录 = 一份简历 × 一个岗位 × 一个规则版本 的评分快照。
--    幂等键：(tenant_id, resume_v2_id, position_id, rule_set_version)
--    同一规则版本下重复筛选为 update；规则版本变化产生新记录。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_screening_result_v2 (
    id                        BIGSERIAL PRIMARY KEY,
    tenant_id                 BIGINT NOT NULL,

    -- 关联实体
    candidate_position_id     BIGINT,                       -- 可空：用于推进 stage
    resume_v2_id              BIGINT NOT NULL,
    position_id               BIGINT,                       -- 可空：通用规则
    rule_set_id               BIGINT,                       -- 可空：未配置规则时使用默认
    rule_set_version          INTEGER,                      -- 快照：本次使用的规则版本

    -- LLM 调用元信息（用于复现）
    llm_provider              VARCHAR(50),
    llm_request_hash          VARCHAR(100),                 -- prompt 哈希，便于复现
    raw_llm_response          TEXT,                         -- LLM 原始响应

    -- 分项评分（0-100）
    education_score           INTEGER NOT NULL DEFAULT 0,
    experience_score          INTEGER NOT NULL DEFAULT 0,
    skills_score              INTEGER NOT NULL DEFAULT 0,
    other_score               INTEGER NOT NULL DEFAULT 0,
    -- 加权总分（按规则权重计算）
    total_score               INTEGER NOT NULL DEFAULT 0,

    -- 推荐等级：STRONG_RECOMMEND / RECOMMEND / PENDING / NOT_RECOMMEND
    recommendation            VARCHAR(30) NOT NULL DEFAULT 'PENDING',

    -- 技能匹配
    matched_skills            VARCHAR(1000),
    missing_skills            VARCHAR(1000),

    -- 证据与风险（JSON 数组字符串）
    -- evidence: [{"dimension":"education","fact":"本科 985","score":90}, ...]
    -- risks: [{"level":"HIGH","desc":"工作年限不足"}, ...]
    evidence                  TEXT,
    risks                     TEXT,

    -- 关键词匹配（规则匹配）
    keyword_match             VARCHAR(2000),
    keyword_score             INTEGER NOT NULL DEFAULT 0,

    -- 文本分析摘要
    highlights                VARCHAR(1000),
    concerns                  VARCHAR(1000),
    summary                   VARCHAR(1000),

    -- 复核状态：AUTO（机器自动）/ CONFIRMED（人工确认）/ OVERRIDDEN（人工覆盖）/ REJECTED（人工否决）
    review_status             VARCHAR(20) NOT NULL DEFAULT 'AUTO',
    reviewed_by               BIGINT,
    reviewed_at               TIMESTAMP,

    -- 人工覆盖后的最终得分与推荐（仅 OVERRIDDEN 时使用）
    final_score               INTEGER,
    final_recommendation      VARCHAR(30),

    -- 双写过渡
    legacy_screening_result_id BIGINT,

    -- 乐观锁与生命周期
    version                   INTEGER NOT NULL DEFAULT 0,
    lifecycle_status          VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by                BIGINT,
    created_at                TIMESTAMP DEFAULT NOW(),
    updated_at                TIMESTAMP DEFAULT NOW(),

    -- 幂等键：同一简历 + 同一岗位 + 同一规则版本 仅一条
    UNIQUE(tenant_id, resume_v2_id, position_id, rule_set_version)
);
CREATE INDEX IF NOT EXISTS idx_screening_v2_tenant
    ON hr_screening_result_v2(tenant_id);
CREATE INDEX IF NOT EXISTS idx_screening_v2_resume
    ON hr_screening_result_v2(tenant_id, resume_v2_id);
CREATE INDEX IF NOT EXISTS idx_screening_v2_position
    ON hr_screening_result_v2(tenant_id, position_id);
CREATE INDEX IF NOT EXISTS idx_screening_v2_candidate_pos
    ON hr_screening_result_v2(tenant_id, candidate_position_id);
CREATE INDEX IF NOT EXISTS idx_screening_v2_rule_set
    ON hr_screening_result_v2(tenant_id, rule_set_id);
CREATE INDEX IF NOT EXISTS idx_screening_v2_review_status
    ON hr_screening_result_v2(tenant_id, review_status);
CREATE INDEX IF NOT EXISTS idx_screening_v2_total_score
    ON hr_screening_result_v2(tenant_id, total_score DESC);

-- ======================================================================
-- 2. hr_screening_review —— 人工复核记录（append-only）
--    一条 V2 结果可有多条复核记录（最新一条决定当前 review_status）。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_screening_review (
    id                        BIGSERIAL PRIMARY KEY,
    tenant_id                 BIGINT NOT NULL,
    result_v2_id              BIGINT NOT NULL,

    -- 复核人
    reviewer_id               BIGINT NOT NULL,

    -- 决策：CONFIRM / OVERRIDE / REJECT
    decision                  VARCHAR(20) NOT NULL,

    -- 覆盖字段（仅 OVERRIDE 时使用）
    override_total_score      INTEGER,
    override_recommendation   VARCHAR(30),
    override_evidence         TEXT,

    -- 评论
    comment                   VARCHAR(2000),

    created_at                TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_screening_review_tenant
    ON hr_screening_review(tenant_id);
CREATE INDEX IF NOT EXISTS idx_screening_review_result
    ON hr_screening_review(tenant_id, result_v2_id);
CREATE INDEX IF NOT EXISTS idx_screening_review_reviewer
    ON hr_screening_review(tenant_id, reviewer_id);
