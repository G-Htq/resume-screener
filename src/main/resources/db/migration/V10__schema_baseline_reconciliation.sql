-- V10: schema baseline reconciliation
-- 目的：把历史上由 Hibernate ddl-auto=update 创建的业务表纳入 Flyway 管理，
--       使 ddl-auto=validate 能在全新 PostgreSQL 上启动通过。
-- 原则：只增不删。已存在的表/列保留原样，不修改类型、不删除字段、不删除数据。
-- 安全性：
--   * 全新数据库：CREATE TABLE IF NOT EXISTS 创建完整业务表，V3/V5/V6/V7 中
--     条件性的 ALTER 因表当时不存在而跳过，最终 schema 与实体一致。
--   * 已有生产数据库：表已由 Hibernate 创建，CREATE TABLE IF NOT EXISTS 跳过；
--     后续 ALTER ADD COLUMN IF NOT EXISTS 仅补齐后续版本新增的列。
-- 业务表清单：
--   1. resumes                —— 简历主表（含 V7 软删除生命周期列）
--   2. job_requirements       —— 岗位需求
--   3. screening_results      —— 筛选结果
--   4. email_import_log       —— 邮件导入日志（含 V5/V6 持久化队列列）

-- ======================================================================
-- 1. resumes
-- ======================================================================
CREATE TABLE IF NOT EXISTS resumes (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT,
    created_at          TIMESTAMP,
    updated_at          TIMESTAMP,
    file_name           VARCHAR(255),
    file_path           VARCHAR(255),
    candidate_name      VARCHAR(255),
    phone               VARCHAR(255),
    email               VARCHAR(255),
    gender              VARCHAR(255),
    age                 INTEGER NOT NULL DEFAULT 0,
    education           VARCHAR(255),
    school              VARCHAR(255),
    major               VARCHAR(255),
    work_years          DOUBLE PRECISION NOT NULL DEFAULT 0,
    skills              VARCHAR(2000),
    work_experiences    VARCHAR(5000),
    self_evaluation     VARCHAR(2000),
    raw_text            VARCHAR(10000),
    status              VARCHAR(20) DEFAULT 'PENDING',
    dedup_status        VARCHAR(20) DEFAULT 'NEW',
    intent_position     VARCHAR(500),
    intent_analysis     TEXT,
    suggested_jobs      VARCHAR(2000),
    duplicate_of_id     BIGINT,
    lifecycle_status    VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    deleted_at          TIMESTAMP,
    deleted_by          BIGINT,
    delete_reason       VARCHAR(500)
);

-- 软删除生命周期列（与 V7 等价，覆盖 fresh install V7 跳过的情况）
ALTER TABLE resumes ADD COLUMN IF NOT EXISTS lifecycle_status VARCHAR(20) DEFAULT 'ACTIVE';
ALTER TABLE resumes ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP;
ALTER TABLE resumes ADD COLUMN IF NOT EXISTS deleted_by BIGINT;
ALTER TABLE resumes ADD COLUMN IF NOT EXISTS delete_reason VARCHAR(500);
DO $$
BEGIN
    IF to_regclass('public.resumes') IS NOT NULL THEN
        UPDATE resumes SET lifecycle_status = 'ACTIVE' WHERE lifecycle_status IS NULL;
        ALTER TABLE resumes ALTER COLUMN lifecycle_status SET DEFAULT 'ACTIVE';
        ALTER TABLE resumes ALTER COLUMN lifecycle_status SET NOT NULL;
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_resume_tenant_lifecycle_deleted
    ON resumes(tenant_id, lifecycle_status, deleted_at);
CREATE INDEX IF NOT EXISTS idx_resume_tenant_status
    ON resumes(tenant_id, status);

-- ======================================================================
-- 2. job_requirements
-- ======================================================================
CREATE TABLE IF NOT EXISTS job_requirements (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT,
    created_at          TIMESTAMP,
    updated_at          TIMESTAMP,
    job_name            VARCHAR(255) NOT NULL,
    job_type            VARCHAR(20),
    department          VARCHAR(255),
    min_education       VARCHAR(255),
    preferred_majors    VARCHAR(255),
    min_work_years      INTEGER NOT NULL DEFAULT 0,
    max_work_years      INTEGER NOT NULL DEFAULT 99,
    preferred_fields    VARCHAR(255),
    must_have_skills    VARCHAR(1000),
    nice_to_have_skills VARCHAR(1000),
    keywords            VARCHAR(1000),
    min_age             INTEGER NOT NULL DEFAULT 18,
    max_age             INTEGER NOT NULL DEFAULT 65,
    location            VARCHAR(255),
    remarks             VARCHAR(2000),
    weight_education    DOUBLE PRECISION NOT NULL DEFAULT 0.20,
    weight_experience   DOUBLE PRECISION NOT NULL DEFAULT 0.30,
    weight_skills       DOUBLE PRECISION NOT NULL DEFAULT 0.40,
    weight_other        DOUBLE PRECISION NOT NULL DEFAULT 0.10,
    manpower_plan_id    BIGINT,
    active              BOOLEAN NOT NULL DEFAULT TRUE,
    headcount           INTEGER,
    urgency             VARCHAR(10)
);

CREATE INDEX IF NOT EXISTS idx_job_requirements_tenant_active
    ON job_requirements(tenant_id, active);

-- ======================================================================
-- 3. screening_results
-- ======================================================================
CREATE TABLE IF NOT EXISTS screening_results (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT,
    created_at          TIMESTAMP,
    updated_at          TIMESTAMP,
    resume_id           BIGINT,
    job_id              BIGINT,
    total_score         INTEGER NOT NULL DEFAULT 0,
    recommendation      VARCHAR(255),
    education_analysis  VARCHAR(500),
    experience_analysis VARCHAR(500),
    skills_analysis     VARCHAR(500),
    matched_skills      VARCHAR(500),
    missing_skills      VARCHAR(500),
    highlights          VARCHAR(1000),
    concerns            VARCHAR(1000),
    summary             VARCHAR(500),
    llm_provider        VARCHAR(50),
    keyword_match       VARCHAR(1000),
    keyword_score       INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_screening_results_tenant_resume
    ON screening_results(tenant_id, resume_id);
CREATE INDEX IF NOT EXISTS idx_screening_results_tenant_job
    ON screening_results(tenant_id, job_id);

-- ======================================================================
-- 4. email_import_log
-- ======================================================================
CREATE TABLE IF NOT EXISTS email_import_log (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT,
    created_at          TIMESTAMP,
    updated_at          TIMESTAMP,
    message_uid         BIGINT NOT NULL,
    message_subject     VARCHAR(500),
    sender              VARCHAR(200),
    attachment_name     VARCHAR(300) NOT NULL,
    message_date        TIMESTAMP,
    resume_id           BIGINT,
    import_status       VARCHAR(30),
    fail_reason         VARCHAR(500),
    provider            VARCHAR(50),
    auto_screen         BOOLEAN NOT NULL DEFAULT FALSE,
    parse_attempts      INTEGER NOT NULL DEFAULT 0,
    next_attempt_at     TIMESTAMP,
    parse_started_at    TIMESTAMP,
    parse_completed_at  TIMESTAMP,
    file_path           VARCHAR(500)
);

-- 持久化解析队列列（与 V5/V6 等价，覆盖 fresh install V5/V6 跳过的情况）
ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS provider VARCHAR(50);
ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS auto_screen BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS parse_attempts INTEGER NOT NULL DEFAULT 0;
ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS next_attempt_at TIMESTAMP;
ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS parse_started_at TIMESTAMP;
ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS parse_completed_at TIMESTAMP;
ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS file_path VARCHAR(500);

-- 唯一约束：同一封邮件（IMAP UID）的同一个附件只导入一次
-- 使用唯一索引而非表约束，便于 IF NOT EXISTS 幂等
CREATE UNIQUE INDEX IF NOT EXISTS uk_email_import_uid_att
    ON email_import_log(tenant_id, message_uid, attachment_name);
CREATE INDEX IF NOT EXISTS idx_email_import_parse_queue
    ON email_import_log(import_status, next_attempt_at, message_date, id);
CREATE INDEX IF NOT EXISTS idx_email_import_manual_review_cleanup
    ON email_import_log(tenant_id, import_status, created_at);
