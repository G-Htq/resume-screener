-- V2: 招聘配置模块扩展
-- 添加人力编制规划、招聘计划、面试流程、招聘统计等表

-- ===== 1. 人力编制规划 =====

CREATE TABLE IF NOT EXISTS hr_department (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT NOT NULL,
    dept_code       VARCHAR(50) NOT NULL,
    dept_name       VARCHAR(100) NOT NULL,
    parent_id       BIGINT,
    manager_id      BIGINT,
    status          VARCHAR(20) DEFAULT 'ACTIVE',
    created_at      TIMESTAMP DEFAULT NOW(),
    updated_at      TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, dept_code)
);

CREATE TABLE IF NOT EXISTS hr_manpower_plan (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT NOT NULL,
    year            INT NOT NULL,
    month           INT,
    department_id   BIGINT NOT NULL REFERENCES hr_department(id),
    position_name   VARCHAR(100) NOT NULL,
    headcount       INT NOT NULL DEFAULT 0,
    current_count   INT DEFAULT 0,
    gap_count       INT DEFAULT 0,
    reason          VARCHAR(500),
    status          VARCHAR(20) DEFAULT 'DRAFT',
    approved_by     BIGINT,
    approved_at     TIMESTAMP,
    created_by      BIGINT,
    created_at      TIMESTAMP DEFAULT NOW(),
    updated_at      TIMESTAMP DEFAULT NOW()
);

-- ===== 2. 招聘计划 =====

CREATE TABLE IF NOT EXISTS hr_recruitment_plan (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT NOT NULL,
    plan_no         VARCHAR(50) UNIQUE NOT NULL,
    title           VARCHAR(200) NOT NULL,
    year            INT NOT NULL,
    month           INT,
    department_id   BIGINT REFERENCES hr_department(id),
    position_name   VARCHAR(100) NOT NULL,
    headcount       INT NOT NULL DEFAULT 1,
    job_description TEXT,
    requirements    TEXT,
    salary_min      DECIMAL(10,2),
    salary_max      DECIMAL(10,2),
    channel         VARCHAR(200),
    urgency         VARCHAR(20) DEFAULT 'NORMAL',
    expected_date   DATE,
    status          VARCHAR(20) DEFAULT 'DRAFT',
    approved_by     BIGINT,
    approved_at     TIMESTAMP,
    created_by      BIGINT,
    created_at      TIMESTAMP DEFAULT NOW(),
    updated_at      TIMESTAMP DEFAULT NOW()
);

-- ===== 3. 面试流程 =====

CREATE TABLE IF NOT EXISTS hr_interview (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT NOT NULL,
    resume_id       BIGINT,
    plan_id         BIGINT REFERENCES hr_recruitment_plan(id),
    candidate_name  VARCHAR(100) NOT NULL,
    phone           VARCHAR(20),
    email           VARCHAR(100),
    interview_round VARCHAR(20) NOT NULL,
    interview_time  TIMESTAMP,
    interviewer_id  BIGINT,
    interviewer_name VARCHAR(100),
    location        VARCHAR(200),
    result          VARCHAR(20),
    score           INT,
    comments        TEXT,
    status          VARCHAR(20) DEFAULT 'SCHEDULED',
    created_at      TIMESTAMP DEFAULT NOW(),
    updated_at      TIMESTAMP DEFAULT NOW()
);

-- ===== 4. Offer管理 =====

CREATE TABLE IF NOT EXISTS hr_offer (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT NOT NULL,
    interview_id    BIGINT REFERENCES hr_interview(id),
    candidate_name  VARCHAR(100) NOT NULL,
    position_name   VARCHAR(100) NOT NULL,
    department_id   BIGINT REFERENCES hr_department(id),
    salary_offer    DECIMAL(10,2) NOT NULL,
    benefits        TEXT,
    entry_date      DATE,
    offer_status    VARCHAR(20) DEFAULT 'PENDING',
    sent_at         TIMESTAMP,
    confirmed_at    TIMESTAMP,
    rejected_at     TIMESTAMP,
    reject_reason   VARCHAR(500),
    created_by      BIGINT,
    created_at      TIMESTAMP DEFAULT NOW(),
    updated_at      TIMESTAMP DEFAULT NOW()
);

-- ===== 5. 招聘渠道 =====

CREATE TABLE IF NOT EXISTS hr_recruitment_channel (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT NOT NULL,
    channel_name    VARCHAR(100) NOT NULL,
    channel_type    VARCHAR(50),
    contact_info    VARCHAR(200),
    cost_per_year   DECIMAL(10,2),
    status          VARCHAR(20) DEFAULT 'ACTIVE',
    created_at      TIMESTAMP DEFAULT NOW()
);

-- ===== 6. 招聘统计 =====

CREATE TABLE IF NOT EXISTS hr_recruitment_stats (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT NOT NULL,
    stat_date       DATE NOT NULL,
    channel_id      BIGINT REFERENCES hr_recruitment_channel(id),
    resume_count    INT DEFAULT 0,
    invite_count    INT DEFAULT 0,
    interview_count INT DEFAULT 0,
    pass_count      INT DEFAULT 0,
    offer_count     INT DEFAULT 0,
    entry_count     INT DEFAULT 0,
    created_at      TIMESTAMP DEFAULT NOW()
);

-- ===== 索引 =====

CREATE INDEX IF NOT EXISTS idx_dept_tenant ON hr_department(tenant_id);
CREATE INDEX IF NOT EXISTS idx_manpower_tenant ON hr_manpower_plan(tenant_id);
CREATE INDEX IF NOT EXISTS idx_manpower_dept ON hr_manpower_plan(department_id);
CREATE INDEX IF NOT EXISTS idx_plan_tenant ON hr_recruitment_plan(tenant_id);
CREATE INDEX IF NOT EXISTS idx_plan_dept ON hr_recruitment_plan(department_id);
CREATE INDEX IF NOT EXISTS idx_interview_resume ON hr_interview(resume_id);
CREATE INDEX IF NOT EXISTS idx_interview_plan ON hr_interview(plan_id);
CREATE INDEX IF NOT EXISTS idx_offer_interview ON hr_offer(interview_id);

-- ===== 初始数据 =====

-- 默认部门
INSERT INTO hr_department (tenant_id, dept_code, dept_name, status) VALUES
    (1, 'HR', '人力资源部', 'ACTIVE'),
    (1, 'TECH', '技术部', 'ACTIVE'),
    (1, 'SALES', '销售部', 'ACTIVE'),
    (1, 'FINANCE', '财务部', 'ACTIVE'),
    (1, 'OPS', '运营部', 'ACTIVE')
ON CONFLICT (tenant_id, dept_code) DO NOTHING;

-- 默认招聘渠道
INSERT INTO hr_recruitment_channel (tenant_id, channel_name, channel_type, status) VALUES
    (1, 'BOSS直聘', '线上招聘', 'ACTIVE'),
    (1, '智联招聘', '线上招聘', 'ACTIVE'),
    (1, '猎头', '猎头招聘', 'ACTIVE'),
    (1, '校园宣讲', '校园招聘', 'ACTIVE'),
    (1, '内部推荐', '内部招聘', 'ACTIVE'),
    (1, '企业社群', '社群招聘', 'ACTIVE')
ON CONFLICT DO NOTHING;
