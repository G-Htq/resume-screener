-- V11: 组织身份模块（E02）
-- 目的：建立公司、员工、任职档案、员工多部门关系主档，扩展 hr_department 公司归属与外部同步状态。
-- 原则：只增不删；hr_department 已有列保留，仅追加新列。
-- 钉钉外部ID映射复用 external_record_mapping（V8 已建），不重复建表。
--   object_type = 'DEPARTMENT' / 'EMPLOYEE'
--   connector_type = 'DINGTALK'
--   external_id   = 钉钉部门ID / 员工userid
--   local_type    = 'DEPARTMENT' / 'EMPLOYEE'
--   local_id      = hr_department.id / hr_employee.id

-- ======================================================================
-- 1. hr_company —— 公司主档（多租户顶层组织，钉钉 corp 通过 corp_id 关联）
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_company (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT NOT NULL,
    company_code    VARCHAR(50) NOT NULL,
    company_name    VARCHAR(200) NOT NULL,
    parent_id       BIGINT,
    status          VARCHAR(20) DEFAULT 'ACTIVE',
    corp_id         VARCHAR(100),
    created_at      TIMESTAMP DEFAULT NOW(),
    updated_at      TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, company_code)
);
CREATE INDEX IF NOT EXISTS idx_company_tenant ON hr_company(tenant_id);

-- ======================================================================
-- 2. hr_department 扩展列 —— 公司归属、外部ID、同步状态、生命周期
-- ======================================================================
ALTER TABLE hr_department ADD COLUMN IF NOT EXISTS company_id BIGINT;
ALTER TABLE hr_department ADD COLUMN IF NOT EXISTS external_full_path VARCHAR(500);
ALTER TABLE hr_department ADD COLUMN IF NOT EXISTS external_parent_id VARCHAR(100);
ALTER TABLE hr_department ADD COLUMN IF NOT EXISTS external_status VARCHAR(20);
ALTER TABLE hr_department ADD COLUMN IF NOT EXISTS synced_at TIMESTAMP;
ALTER TABLE hr_department ADD COLUMN IF NOT EXISTS sync_source VARCHAR(20);
ALTER TABLE hr_department ADD COLUMN IF NOT EXISTS lifecycle_status VARCHAR(20) DEFAULT 'ACTIVE';
CREATE INDEX IF NOT EXISTS idx_department_company ON hr_department(company_id);
CREATE INDEX IF NOT EXISTS idx_department_external_parent ON hr_department(external_parent_id);
CREATE INDEX IF NOT EXISTS idx_department_tenant_external
    ON hr_department(tenant_id, external_parent_id);

-- ======================================================================
-- 3. hr_employee —— 员工主档
--    phone/email 明文由应用层做信封加密，phone_hash/email_hash 用于等值搜索
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_employee (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT NOT NULL,
    employee_no         VARCHAR(50),
    name                VARCHAR(100) NOT NULL,
    gender              VARCHAR(10),
    phone               VARCHAR(255),
    phone_hash          VARCHAR(64),
    email               VARCHAR(255),
    email_hash          VARCHAR(64),
    avatar              VARCHAR(500),
    employment_status   VARCHAR(20) DEFAULT 'ON_JOB',
    hired_at            DATE,
    resigned_at         DATE,
    dingtalk_user_id    VARCHAR(100),
    union_id            VARCHAR(100),
    open_id             VARCHAR(100),
    job_number          VARCHAR(50),
    title               VARCHAR(100),
    work_location       VARCHAR(200),
    lifecycle_status    VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at          TIMESTAMP DEFAULT NOW(),
    updated_at          TIMESTAMP DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_employee_tenant ON hr_employee(tenant_id);
CREATE INDEX IF NOT EXISTS idx_employee_tenant_status ON hr_employee(tenant_id, employment_status);
CREATE INDEX IF NOT EXISTS idx_employee_dingtalk_user ON hr_employee(tenant_id, dingtalk_user_id);
CREATE INDEX IF NOT EXISTS idx_employee_phone_hash ON hr_employee(tenant_id, phone_hash);
CREATE INDEX IF NOT EXISTS idx_employee_email_hash ON hr_employee(tenant_id, email_hash);
CREATE INDEX IF NOT EXISTS idx_employee_job_number ON hr_employee(tenant_id, job_number);

-- ======================================================================
-- 4. hr_employee_department —— 员工当前多部门关系快照
--    每次同步按员工全量替换，表达"当前所在部门"
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_employee_department (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT NOT NULL,
    employee_id     BIGINT NOT NULL,
    department_id   BIGINT NOT NULL,
    is_primary      BOOLEAN NOT NULL DEFAULT FALSE,
    synced_at       TIMESTAMP DEFAULT NOW(),
    created_at      TIMESTAMP DEFAULT NOW(),
    updated_at      TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, employee_id, department_id)
);
CREATE INDEX IF NOT EXISTS idx_emp_dept_employee ON hr_employee_department(tenant_id, employee_id);
CREATE INDEX IF NOT EXISTS idx_emp_dept_department ON hr_employee_department(tenant_id, department_id);

-- ======================================================================
-- 5. hr_employment —— 任职历史档案（append-only）
--    end_date 为空表示当前在职；离职/转岗后写入新行，旧行 end_date 关闭
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_employment (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT NOT NULL,
    employee_id     BIGINT NOT NULL,
    department_id   BIGINT,
    position_name   VARCHAR(100),
    employee_type   VARCHAR(20) DEFAULT 'FULL_TIME',
    is_primary      BOOLEAN NOT NULL DEFAULT FALSE,
    start_date      DATE,
    end_date        DATE,
    reason          VARCHAR(200),
    lifecycle_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at      TIMESTAMP DEFAULT NOW(),
    updated_at      TIMESTAMP DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_employment_employee ON hr_employment(tenant_id, employee_id);
CREATE INDEX IF NOT EXISTS idx_employment_active ON hr_employment(tenant_id, end_date);
CREATE INDEX IF NOT EXISTS idx_employment_department ON hr_employment(tenant_id, department_id);
