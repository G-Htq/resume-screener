-- V12: 岗位编制模块（E03）
-- 目的：
--   1. 建立统一岗位主档 hr_position（全公司共享职务，与部门解耦）；
--   2. 建立岗位-部门分配关系 hr_position_assignment（某部门拥有某岗位）；
--   3. 建立筛选规则版本 hr_screening_rule_set（按岗位+版本发布，发布后不可改）；
--   4. 扩展 hr_manpower_plan 支持计划编码、周期类型、乐观锁；
--   5. 新建 hr_manpower_line 编制明细行（计划下每部门每岗位一行）；
--   6. 保留旧字段（position_name 等）作为历史快照，保证回切兼容。
-- 原则：只增不删；JobRequirement 旧表保留，后续 E05 再做数据迁移。

-- ======================================================================
-- 1. hr_position —— 统一岗位主档
--    一个 position 是"全公司共享的职务定义"，不绑定部门；
--    部门通过 hr_position_assignment 关联到岗位。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_position (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT NOT NULL,
    position_code   VARCHAR(50) NOT NULL,
    position_name   VARCHAR(100) NOT NULL,
    job_family      VARCHAR(20),  -- TECH/SALES/MANAGEMENT/ADMIN/MEDICAL/FINANCE/OTHER
    level           VARCHAR(20),  -- P1/P2/.../M1/M2/...
    description     VARCHAR(1000),
    lifecycle_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at      TIMESTAMP DEFAULT NOW(),
    updated_at      TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, position_code)
);
CREATE INDEX IF NOT EXISTS idx_position_tenant ON hr_position(tenant_id);
CREATE INDEX IF NOT EXISTS idx_position_tenant_family
    ON hr_position(tenant_id, job_family);
CREATE INDEX IF NOT EXISTS idx_position_tenant_status
    ON hr_position(tenant_id, lifecycle_status);

-- ======================================================================
-- 2. hr_position_assignment —— 岗位-部门分配关系
--    表达"研发部有 Java 工程师岗位"，可设默认编制数。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_position_assignment (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    position_id       BIGINT NOT NULL,
    department_id     BIGINT NOT NULL,
    headcount_default INTEGER NOT NULL DEFAULT 1,
    lifecycle_status  VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, position_id, department_id)
);
CREATE INDEX IF NOT EXISTS idx_pos_assign_position ON hr_position_assignment(tenant_id, position_id);
CREATE INDEX IF NOT EXISTS idx_pos_assign_department ON hr_position_assignment(tenant_id, department_id);

-- ======================================================================
-- 3. hr_screening_rule_set —— 筛选规则版本
--    每次发布生成新 version，已发布规则不可修改；
--    position_id 为空表示通用规则；
--    rule_json 存储扩展规则（PostgreSQL JSONB，开发期 H2 用 TEXT 兼容）。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_screening_rule_set (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT NOT NULL,
    position_id         BIGINT,                     -- nullable: 通用规则
    version             INTEGER NOT NULL DEFAULT 1,
    status              VARCHAR(20) NOT NULL DEFAULT 'DRAFT', -- DRAFT/PUBLISHED/ARCHIVED
    -- 学历/经验/技能/关键词 与 JobRequirement 字段对齐，便于迁移
    min_education       VARCHAR(20),
    preferred_majors    VARCHAR(500),
    min_work_years      INTEGER DEFAULT 0,
    max_work_years      INTEGER DEFAULT 99,
    preferred_fields    VARCHAR(500),
    must_have_skills    VARCHAR(1000),
    nice_to_have_skills VARCHAR(1000),
    keywords            VARCHAR(1000),
    min_age             INTEGER DEFAULT 18,
    max_age             INTEGER DEFAULT 65,
    -- 权重（0-1，四项之和应为 1.0）
    weight_education    DOUBLE PRECISION DEFAULT 0.20,
    weight_experience   DOUBLE PRECISION DEFAULT 0.30,
    weight_skills       DOUBLE PRECISION DEFAULT 0.40,
    weight_other        DOUBLE PRECISION DEFAULT 0.10,
    -- 扩展规则 JSON（PostgreSQL: JSONB; H2: TEXT，由 Hibernate 自动处理）
    rule_json           TEXT,
    valid_from          TIMESTAMP,
    valid_to            TIMESTAMP,
    published_by        BIGINT,
    published_at        TIMESTAMP,
    created_by          BIGINT,
    created_at          TIMESTAMP DEFAULT NOW(),
    updated_at          TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, position_id, version)
);
CREATE INDEX IF NOT EXISTS idx_rule_set_tenant ON hr_screening_rule_set(tenant_id);
CREATE INDEX IF NOT EXISTS idx_rule_set_position
    ON hr_screening_rule_set(tenant_id, position_id, status);

-- ======================================================================
-- 4. hr_manpower_plan 扩展列 —— 计划编码、周期类型、乐观锁
--    旧字段 year/month/department_id/position_name/headcount/current_count/gap_count
--    保留，作为"旧版单行编制"的历史快照；
--    新式编制走 plan + line 两层结构。
-- ======================================================================
ALTER TABLE hr_manpower_plan ADD COLUMN IF NOT EXISTS plan_code VARCHAR(50);
ALTER TABLE hr_manpower_plan ADD COLUMN IF NOT EXISTS period_type VARCHAR(20) DEFAULT 'YEAR'; -- YEAR/QUARTER/MONTH
ALTER TABLE hr_manpower_plan ADD COLUMN IF NOT EXISTS version INTEGER NOT NULL DEFAULT 0;     -- 乐观锁
ALTER TABLE hr_manpower_plan ADD COLUMN IF NOT EXISTS lifecycle_status VARCHAR(20) DEFAULT 'ACTIVE';
CREATE UNIQUE INDEX IF NOT EXISTS idx_manpower_plan_code
    ON hr_manpower_plan(tenant_id, plan_code) WHERE plan_code IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_manpower_plan_period
    ON hr_manpower_plan(tenant_id, period_type, year, month);

-- ======================================================================
-- 5. hr_manpower_line —— 编制明细行（一个计划下每部门每岗位一行）
--    唯一键：tenant + plan + department + position + employment_type
--    gap_count = headcount - current_count，由应用层维护（不入库约束）
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_manpower_line (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT NOT NULL,
    plan_id         BIGINT NOT NULL,
    department_id   BIGINT NOT NULL,
    position_id     BIGINT,
    position_name   VARCHAR(100) NOT NULL,   -- 快照，避免 position 被删除后失联
    employment_type VARCHAR(20) DEFAULT 'FULL_TIME', -- FULL_TIME/PART_TIME/CONTRACT/INTERN
    headcount       INTEGER NOT NULL DEFAULT 0,
    current_count   INTEGER NOT NULL DEFAULT 0,
    gap_count       INTEGER NOT NULL DEFAULT 0,
    note            VARCHAR(500),
    lifecycle_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at      TIMESTAMP DEFAULT NOW(),
    updated_at      TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, plan_id, department_id, position_id, employment_type)
);
CREATE INDEX IF NOT EXISTS idx_manpower_line_plan ON hr_manpower_line(tenant_id, plan_id);
CREATE INDEX IF NOT EXISTS idx_manpower_line_department
    ON hr_manpower_line(tenant_id, department_id);
CREATE INDEX IF NOT EXISTS idx_manpower_line_position
    ON hr_manpower_line(tenant_id, position_id);
