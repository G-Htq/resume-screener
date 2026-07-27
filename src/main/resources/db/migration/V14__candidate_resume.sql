-- V14: 候选简历模块（E05）
-- 目的：
--   1. 拆分原有 resumes 表承担的多重职责：候选人、简历文件、结构化经历、招聘阶段。
--   2. 引入 hr_candidate 候选人主档（一人一条，跨多简历、多岗位）。
--   3. 引入 hr_candidate_position 候选人-岗位投递关系（一人多岗）。
--   4. 引入 hr_resume_v2 简历主表（一份简历对应一份原始文件 + 解析结果）。
--   5. 引入 hr_resume_attachment 简历附件（多版本/多格式）。
--   6. 引入 hr_education、hr_work_experience 结构化经历（与简历关联）。
--   7. 保留旧 resumes 表与 Resume 实体不动，通过 candidate_id 反向关联实现双写过渡。
-- 原则：只增不删；旧 resumes 表保留，后续 E06 再做数据迁移与切换读路径。

-- ======================================================================
-- 1. hr_candidate —— 候选人主档
--    一个 candidate 是"自然人在租户内的唯一档案"，按 (手机号 OR 邮箱 OR 姓名+生日) 去重。
--    candidate 与 resume 是 1:N：一个候选人可投递多份简历（不同岗位/不同版本）。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_candidate (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    candidate_code    VARCHAR(50) NOT NULL,
    full_name         VARCHAR(100) NOT NULL,
    -- 加密存储（手机号/邮箱），此处仅声明字段，加密由应用层完成
    phone_encrypted   VARCHAR(200),
    phone_hash        VARCHAR(100),                 -- 哈希用于等值检索
    email_encrypted   VARCHAR(200),
    email_hash        VARCHAR(100),
    gender            VARCHAR(10),
    birth_date        DATE,
    -- 来源：MANUAL / EMAIL_IMPORT / DINGTALK_REFERRAL / THIRD_PARTY
    source            VARCHAR(30) DEFAULT 'MANUAL',
    -- 当前意向岗位（自由文本快照）
    current_intent    VARCHAR(500),
    -- 人才库标签：JSON 数组字符串，如 ["Java","后端","高潜"]
    tags              VARCHAR(1000),
    -- 候选人整体状态：ACTIVE / BLACKLISTED / DELETED
    lifecycle_status  VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    -- 黑名单原因
    blacklist_reason  VARCHAR(500),
    blacklisted_at    TIMESTAMP,
    blacklisted_by    BIGINT,
    -- 关联到旧 resumes 表的第一份简历 ID（用于双写过渡）
    primary_resume_id BIGINT,
    created_by        BIGINT,
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, candidate_code)
);
CREATE INDEX IF NOT EXISTS idx_candidate_tenant ON hr_candidate(tenant_id);
CREATE INDEX IF NOT EXISTS idx_candidate_tenant_status
    ON hr_candidate(tenant_id, lifecycle_status);
CREATE INDEX IF NOT EXISTS idx_candidate_phone_hash
    ON hr_candidate(tenant_id, phone_hash) WHERE phone_hash IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_candidate_email_hash
    ON hr_candidate(tenant_id, email_hash) WHERE email_hash IS NOT NULL;
-- 业务唯一键：同一租户内，邮箱或手机号任一匹配视为同一候选人。
-- 通过应用层去重 + 数据库部分唯一索引保证：(tenant_id, email_hash) 唯一（非空时）
CREATE UNIQUE INDEX IF NOT EXISTS uk_candidate_tenant_email
    ON hr_candidate(tenant_id, email_hash) WHERE email_hash IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uk_candidate_tenant_phone
    ON hr_candidate(tenant_id, phone_hash) WHERE phone_hash IS NOT NULL;

-- ======================================================================
-- 2. hr_candidate_position —— 候选人-岗位投递关系
--    一个候选人可投递多个岗位（多份简历或多轮面试）。
--    状态机：RESUME_RECEIVED -> PARSING -> PARSED -> SCREENING -> SCREENED
--           -> MANUAL_REVIEW -> SHORTLISTED/SCREEN_REJECTED
--           -> INTERVIEW_PENDING -> INTERVIEW_SCHEDULED -> INTERVIEW_READY
--           -> INTERVIEWING -> EVALUATION_PENDING
--           -> INTERVIEW_PASSED/INTERVIEW_FAILED/NEXT_INTERVIEW_PENDING
--           -> OFFER_APPROVING -> OFFER_APPROVED -> OFFER_SENT
--           -> OFFER_ACCEPTED/OFFER_DECLINED/OFFER_EXPIRED
--           -> ONBOARDING -> HIRED/NO_SHOW
--    每次状态转换写入 hr_candidate_position_log（append-only）。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_candidate_position (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    candidate_id      BIGINT NOT NULL,
    -- 关联到 hr_recruitment_request 或 hr_job_posting（可空，表示通用投递）
    request_id        BIGINT,
    posting_id        BIGINT,
    position_id       BIGINT,
    position_name     VARCHAR(100) NOT NULL,
    -- 本次投递使用的简历
    resume_v2_id      BIGINT,
    -- 旧表简历 ID（双写过渡）
    legacy_resume_id  BIGINT,
    -- 当前主状态（状态机）
    stage             VARCHAR(30) NOT NULL DEFAULT 'RESUME_RECEIVED',
    -- 是否拒绝（终态标记）
    is_rejected       BOOLEAN NOT NULL DEFAULT FALSE,
    rejected_reason   VARCHAR(500),
    rejected_at       TIMESTAMP,
    -- 入职结果
    hired_at          TIMESTAMP,
    -- 乐观锁
    version           INTEGER NOT NULL DEFAULT 0,
    lifecycle_status  VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by        BIGINT,
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, candidate_id, request_id)  -- 同一候选人同一需求仅一条
);
CREATE INDEX IF NOT EXISTS idx_cand_pos_tenant ON hr_candidate_position(tenant_id);
CREATE INDEX IF NOT EXISTS idx_cand_pos_candidate
    ON hr_candidate_position(tenant_id, candidate_id);
CREATE INDEX IF NOT EXISTS idx_cand_pos_request
    ON hr_candidate_position(tenant_id, request_id);
CREATE INDEX IF NOT EXISTS idx_cand_pos_stage
    ON hr_candidate_position(tenant_id, stage);

-- ======================================================================
-- 3. hr_candidate_position_log —— 状态转换日志（append-only）
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_candidate_position_log (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    candidate_position_id BIGINT NOT NULL,
    from_stage        VARCHAR(30),
    to_stage          VARCHAR(30) NOT NULL,
    action            VARCHAR(50),                 -- SUBMIT/PARSE/SCREEN/INTERVIEW...
    reason            VARCHAR(500),
    operated_by       BIGINT,
    operated_at       TIMESTAMP NOT NULL DEFAULT NOW(),
    created_at        TIMESTAMP DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_cand_pos_log_tenant
    ON hr_candidate_position_log(tenant_id, candidate_position_id);

-- ======================================================================
-- 4. hr_resume_v2 —— 简历主表（新）
--    一份简历 = 一份原始文件 + 一份解析结果。
--    与 hr_candidate 是 N:1；与旧 resumes 表通过 legacy_resume_id 双写过渡。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_resume_v2 (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    candidate_id      BIGINT NOT NULL,
    -- 简历版本号（同一候选人多次投递的版本递增）
    resume_version    INTEGER NOT NULL DEFAULT 1,
    -- 原始文件信息
    file_name         VARCHAR(500),
    file_path         VARCHAR(1000),
    file_size         BIGINT,
    file_hash         VARCHAR(100),                 -- 文件哈希，用于幂等去重
    -- 解析后的快照字段（与旧 resumes 字段对齐，便于迁移）
    raw_text          TEXT,
    -- 解析状态：PENDING / PARSING / PARSED / FAILED
    parse_status      VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    parsed_at         TIMESTAMP,
    -- 去重状态：NEW / DUPLICATE / MERGED
    dedup_status      VARCHAR(20) NOT NULL DEFAULT 'NEW',
    duplicate_of_id   BIGINT,                       -- 指向 hr_resume_v2.id
    -- 解析提取的结构化字段（冗余，便于快速检索）
    extracted_name    VARCHAR(100),
    extracted_phone   VARCHAR(100),
    extracted_email   VARCHAR(200),
    extracted_education VARCHAR(20),
    extracted_work_years DOUBLE PRECISION DEFAULT 0,
    extracted_skills  VARCHAR(2000),
    -- 自我评价
    self_evaluation   TEXT,
    -- 来源：EMAIL_IMPORT / MANUAL_UPLOAD / REFERRAL / THIRD_PARTY
    source            VARCHAR(30) DEFAULT 'MANUAL_UPLOAD',
    -- 双写过渡：关联到旧 resumes.id（NULL 表示新简历）
    legacy_resume_id  BIGINT,
    -- 乐观锁与生命周期
    version           INTEGER NOT NULL DEFAULT 0,
    lifecycle_status  VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by        BIGINT,
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_resume_v2_tenant ON hr_resume_v2(tenant_id);
CREATE INDEX IF NOT EXISTS idx_resume_v2_candidate
    ON hr_resume_v2(tenant_id, candidate_id);
CREATE INDEX IF NOT EXISTS idx_resume_v2_parse_status
    ON hr_resume_v2(tenant_id, parse_status);
CREATE INDEX IF NOT EXISTS idx_resume_v2_file_hash
    ON hr_resume_v2(tenant_id, file_hash) WHERE file_hash IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uk_resume_v2_tenant_file_hash
    ON hr_resume_v2(tenant_id, file_hash) WHERE file_hash IS NOT NULL;

-- ======================================================================
-- 5. hr_resume_attachment —— 简历附件（多版本/多格式）
--    一份简历可关联多个附件（原始 PDF、转码后的 DOCX、签名版等）。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_resume_attachment (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    resume_v2_id      BIGINT NOT NULL,
    -- 附件类型：ORIGINAL / CONVERTED / SIGNED / OTHER
    attachment_type   VARCHAR(20) NOT NULL DEFAULT 'ORIGINAL',
    file_name         VARCHAR(500) NOT NULL,
    file_path         VARCHAR(1000) NOT NULL,
    file_size         BIGINT,
    file_hash         VARCHAR(100),
    mime_type         VARCHAR(100),
    -- 乐观锁与生命周期
    version           INTEGER NOT NULL DEFAULT 0,
    lifecycle_status  VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by        BIGINT,
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_resume_attachment_tenant
    ON hr_resume_attachment(tenant_id);
CREATE INDEX IF NOT EXISTS idx_resume_attachment_resume
    ON hr_resume_attachment(tenant_id, resume_v2_id);

-- ======================================================================
-- 6. hr_education —— 教育经历（结构化）
--    与 hr_resume_v2 是 N:1，一条简历可有多段教育经历。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_education (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    resume_v2_id      BIGINT NOT NULL,
    school_name       VARCHAR(200) NOT NULL,
    major             VARCHAR(200),
    -- 学历：HIGH_SCHOOL / ASSOCIATE / BACHELOR / MASTER / DOCTORATE / OTHER
    degree            VARCHAR(20),
    start_date        DATE,
    end_date          DATE,
    -- 是否最高学历
    is_highest        BOOLEAN NOT NULL DEFAULT FALSE,
    -- GPA / 排名（可选）
    gpa               VARCHAR(20),
    sort_order        INTEGER NOT NULL DEFAULT 0,
    lifecycle_status  VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_education_tenant ON hr_education(tenant_id);
CREATE INDEX IF NOT EXISTS idx_education_resume
    ON hr_education(tenant_id, resume_v2_id);

-- ======================================================================
-- 7. hr_work_experience —— 工作经历（结构化）
--    与 hr_resume_v2 是 N:1，一条简历可有多段工作经历。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_work_experience (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    resume_v2_id      BIGINT NOT NULL,
    company_name      VARCHAR(200) NOT NULL,
    position_title    VARCHAR(200),
    department        VARCHAR(200),
    start_date        DATE,
    end_date          DATE,                          -- NULL 表示至今
    -- 工作内容描述
    description       TEXT,
    -- 工作年限（按月计算精度，由应用层填充）
    duration_months   INTEGER,
    -- 是否当前在职
    is_current        BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order        INTEGER NOT NULL DEFAULT 0,
    lifecycle_status  VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_work_exp_tenant ON hr_work_experience(tenant_id);
CREATE INDEX IF NOT EXISTS idx_work_exp_resume
    ON hr_work_experience(tenant_id, resume_v2_id);
