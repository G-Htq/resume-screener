-- V13: 招聘需求模块（E04）
-- 目的：
--   1. 建立招聘需求主表 hr_recruitment_request（部门申请，关联编制行和岗位）；
--   2. 建立需求变更日志 hr_request_change（append-only，记录所有字段变更）；
--   3. 建立审批实例 hr_approval_instance（简道云审批关联）；
--   4. 建立 hr_plan_request_link 计划-需求多对多关联（一个计划可汇总多个需求）；
--   5. 建立岗位发布 hr_job_posting（计划对外发布的岗位广告）；
--   6. 扩展 hr_recruitment_plan 添加 lifecycle_status、version（乐观锁）。
-- 原则：只增不删；旧 RecruitmentPlan 字段保留，新式招聘走 request + plan + posting 三层。

-- ======================================================================
-- 1. hr_recruitment_request —— 招聘需求主表
--    部门发起的招聘申请，关联编制行（manpower_line_id）和岗位（position_id）。
--    状态机：DRAFT -> SUBMITTED -> APPROVING -> APPROVED -> CONVERTED/CLOSED
--                      |                          |
--                      +-> REJECTED               +-> CANCELLED
--    超编判断：headcount > 部门总缺口（hr_manpower_line.gap_count 之和）时 over_quota=true
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_recruitment_request (
    id                 BIGSERIAL PRIMARY KEY,
    tenant_id          BIGINT NOT NULL,
    request_code       VARCHAR(50) NOT NULL,        -- 业务编码，便于人类阅读
    title              VARCHAR(200) NOT NULL,
    department_id      BIGINT NOT NULL,
    position_id        BIGINT,                      -- 关联 hr_position
    position_name      VARCHAR(100) NOT NULL,       -- 快照
    manpower_plan_id   BIGINT,                      -- 关联 hr_manpower_plan
    manpower_line_id   BIGINT,                      -- 关联 hr_manpower_line（精确到编制行）
    employment_type    VARCHAR(20) DEFAULT 'FULL_TIME', -- FULL_TIME/PART_TIME/CONTRACT/INTERN
    headcount          INTEGER NOT NULL DEFAULT 1,  -- 申请招聘人数
    urgency            VARCHAR(20) DEFAULT 'NORMAL',-- HIGH/NORMAL/LOW
    expected_date      DATE,                        -- 期望到岗日期
    job_description    TEXT,
    requirements       TEXT,
    salary_min         DECIMAL(10,2),
    salary_max         DECIMAL(10,2),
    -- 超编判断
    over_quota         BOOLEAN NOT NULL DEFAULT FALSE, -- headcount > 部门缺口时为 true
    over_quota_reason  VARCHAR(500),
    -- 状态机
    status             VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    -- DRAFT/SUBMITTED/APPROVING/APPROVED/REJECTED/CONVERTED/CANCELLED/CLOSED
    submitted_by       BIGINT,
    submitted_at       TIMESTAMP,
    approved_by        BIGINT,
    approved_at        TIMESTAMP,
    rejected_by        BIGINT,
    rejected_at        TIMESTAMP,
    rejected_reason    VARCHAR(500),
    cancelled_by       BIGINT,
    cancelled_at       TIMESTAMP,
    closed_at          TIMESTAMP,
    -- 关联审批
    approval_instance_id BIGINT,                    -- 关联 hr_approval_instance
    -- 关联已转换的招聘计划
    converted_plan_id  BIGINT,                      -- 转换为招聘计划后回写
    -- 乐观锁与生命周期
    version            INTEGER NOT NULL DEFAULT 0,
    lifecycle_status   VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by         BIGINT,
    created_at         TIMESTAMP DEFAULT NOW(),
    updated_at         TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, request_code)
);
CREATE INDEX IF NOT EXISTS idx_req_tenant ON hr_recruitment_request(tenant_id);
CREATE INDEX IF NOT EXISTS idx_req_department ON hr_recruitment_request(tenant_id, department_id);
CREATE INDEX IF NOT EXISTS idx_req_position ON hr_recruitment_request(tenant_id, position_id);
CREATE INDEX IF NOT EXISTS idx_req_status ON hr_recruitment_request(tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_req_manpower_plan ON hr_recruitment_request(tenant_id, manpower_plan_id);
CREATE INDEX IF NOT EXISTS idx_req_manpower_line ON hr_recruitment_request(tenant_id, manpower_line_id);

-- ======================================================================
-- 2. hr_request_change —— 需求变更日志（append-only）
--    记录需求的所有字段变更：headcount、expected_date、requirements 等。
--    变更必须经过审批（已 APPROVED 的需求变更需要重新审批）。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_request_change (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT NOT NULL,
    request_id      BIGINT NOT NULL,
    change_type     VARCHAR(30) NOT NULL,  -- CREATE/UPDATE/HEADCOUNT_CHANGE/STATUS_CHANGE/CANCEL
    field_name      VARCHAR(50),           -- 变更字段（UPDATE 类型时填写）
    old_value       TEXT,
    new_value       TEXT,
    reason          VARCHAR(500),
    operated_by     BIGINT,
    operated_at     TIMESTAMP DEFAULT NOW(),
    created_at      TIMESTAMP DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_req_change_request ON hr_request_change(tenant_id, request_id);
CREATE INDEX IF NOT EXISTS idx_req_change_type ON hr_request_change(tenant_id, change_type);

-- ======================================================================
-- 3. hr_approval_instance —— 审批实例
--    关联简道云审批流程，记录审批状态、审批人、审批意见。
--    简道云审批流通过 webhook 推送状态变更，本表持久化审批实例。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_approval_instance (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT NOT NULL,
    business_type       VARCHAR(30) NOT NULL,  -- RECRUITMENT_REQUEST/PLAN_CHANGE/OFFER 等
    business_id         BIGINT NOT NULL,       -- 关联业务实体 ID
    approval_code       VARCHAR(100),          -- 简道云审批实例编码
    external_approval_id VARCHAR(100),         -- 简道云审批实例 ID
    status              VARCHAR(20) NOT NULL DEFAULT 'PENDING', -- PENDING/APPROVED/REJECTED/CANCELLED
    current_step        VARCHAR(100),          -- 当前审批节点名称
    submitted_by        BIGINT,
    submitted_at        TIMESTAMP,
    approved_by         BIGINT,
    approved_at         TIMESTAMP,
    rejected_by         BIGINT,
    rejected_at         TIMESTAMP,
    rejected_reason     VARCHAR(500),
    payload             TEXT,                  -- 提交给简道云的表单数据 JSON 快照
    created_at          TIMESTAMP DEFAULT NOW(),
    updated_at          TIMESTAMP DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_approval_tenant ON hr_approval_instance(tenant_id);
CREATE INDEX IF NOT EXISTS idx_approval_business
    ON hr_approval_instance(tenant_id, business_type, business_id);
CREATE INDEX IF NOT EXISTS idx_approval_external
    ON hr_approval_instance(tenant_id, external_approval_id);

-- ======================================================================
-- 4. hr_recruitment_plan 扩展列 —— 生命周期、乐观锁
--    旧字段（status 等）保留，新式计划支持 lifecycle_status 和 version。
-- ======================================================================
ALTER TABLE hr_recruitment_plan ADD COLUMN IF NOT EXISTS lifecycle_status VARCHAR(20) DEFAULT 'ACTIVE';
ALTER TABLE hr_recruitment_plan ADD COLUMN IF NOT EXISTS version INTEGER NOT NULL DEFAULT 0;
ALTER TABLE hr_recruitment_plan ADD COLUMN IF NOT EXISTS closed_at TIMESTAMP;
ALTER TABLE hr_recruitment_plan ADD COLUMN IF NOT EXISTS closed_by BIGINT;

-- ======================================================================
-- 5. hr_plan_request_link —— 计划-需求多对多关联
--    一个招聘计划可汇总多个招聘需求；一个需求只能转换为一个计划。
--    转换后需求状态变为 CONVERTED，link 表记录转换关系。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_plan_request_link (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT NOT NULL,
    plan_id         BIGINT NOT NULL,
    request_id      BIGINT NOT NULL,
    converted_at    TIMESTAMP DEFAULT NOW(),
    converted_by    BIGINT,
    created_at      TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, request_id)   -- 一个需求只能转换为一个计划
);
CREATE INDEX IF NOT EXISTS idx_plan_req_link_plan ON hr_plan_request_link(tenant_id, plan_id);
CREATE INDEX IF NOT EXISTS idx_plan_req_link_request ON hr_plan_request_link(tenant_id, request_id);

-- ======================================================================
-- 6. hr_job_posting —— 岗位发布
--    招聘计划对外发布的岗位广告，可发布到多个渠道（BOSS/智联/官网等）。
--    状态机：DRAFT -> PUBLISHED -> CLOSED
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_job_posting (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT NOT NULL,
    posting_code    VARCHAR(50) NOT NULL,
    plan_id         BIGINT NOT NULL,
    position_id     BIGINT,
    position_name   VARCHAR(100) NOT NULL,       -- 快照
    title           VARCHAR(200) NOT NULL,       -- 对外标题
    department_id   BIGINT NOT NULL,
    department_name VARCHAR(100) NOT NULL,       -- 快照
    headcount       INTEGER NOT NULL DEFAULT 1,
    job_description TEXT,
    requirements    TEXT,
    salary_min      DECIMAL(10,2),
    salary_max      DECIMAL(10,2),
    location        VARCHAR(200),
    channel         VARCHAR(200),                -- BOSS/智联/官网/猎头/内推
    external_posting_id VARCHAR(100),            -- 外部渠道岗位 ID
    status          VARCHAR(20) NOT NULL DEFAULT 'DRAFT', -- DRAFT/PUBLISHED/CLOSED
    published_by    BIGINT,
    published_at    TIMESTAMP,
    closed_by       BIGINT,
    closed_at       TIMESTAMP,
    -- 乐观锁与生命周期
    version         INTEGER NOT NULL DEFAULT 0,
    lifecycle_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by      BIGINT,
    created_at      TIMESTAMP DEFAULT NOW(),
    updated_at      TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, posting_code)
);
CREATE INDEX IF NOT EXISTS idx_posting_tenant ON hr_job_posting(tenant_id);
CREATE INDEX IF NOT EXISTS idx_posting_plan ON hr_job_posting(tenant_id, plan_id);
CREATE INDEX IF NOT EXISTS idx_posting_status ON hr_job_posting(tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_posting_external
    ON hr_job_posting(tenant_id, external_posting_id);
