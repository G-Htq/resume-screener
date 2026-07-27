-- V1: Multi-tenant foundation
-- Business tables (job_requirements, resumes, screening_results) will be created
-- by Hibernate ddl-auto=update AFTER this migration runs.

-- ===== System tables =====

CREATE TABLE IF NOT EXISTS sys_tenant (
    id              BIGSERIAL PRIMARY KEY,
    tenant_code     VARCHAR(50) UNIQUE NOT NULL,
    tenant_name     VARCHAR(100) NOT NULL,
    parent_id       BIGINT,
    contact_person  VARCHAR(50),
    contact_email   VARCHAR(100),
    contact_phone   VARCHAR(20),
    status          VARCHAR(20) DEFAULT 'ACTIVE',
    created_at      TIMESTAMP DEFAULT NOW(),
    updated_at      TIMESTAMP DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS sys_user (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT NOT NULL REFERENCES sys_tenant(id),
    username        VARCHAR(50) UNIQUE NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    real_name       VARCHAR(50),
    phone           VARCHAR(20),
    email           VARCHAR(100),
    status          VARCHAR(20) DEFAULT 'ACTIVE',
    created_at      TIMESTAMP DEFAULT NOW(),
    updated_at      TIMESTAMP DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS sys_role (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT REFERENCES sys_tenant(id),
    role_code       VARCHAR(50) NOT NULL,
    role_name       VARCHAR(50) NOT NULL,
    description     VARCHAR(200),
    created_at      TIMESTAMP DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS sys_user_role (
    user_id         BIGINT NOT NULL REFERENCES sys_user(id),
    role_id         BIGINT NOT NULL REFERENCES sys_role(id),
    PRIMARY KEY (user_id, role_id)
);

-- ===== Seed data =====

-- Default tenant
INSERT INTO sys_tenant (id, tenant_code, tenant_name, status)
VALUES (1, 'DEFAULT', '默认部门（总部）', 'ACTIVE')
ON CONFLICT (id) DO NOTHING;

-- Default roles
INSERT INTO sys_role (tenant_id, role_code, role_name, description) VALUES
    (NULL, 'SUPER_ADMIN', '超级管理员', '跨部门全权限'),
    (1, 'TENANT_ADMIN', '部门管理员', '本部门全权限'),
    (1, 'HR_MANAGER', 'HR经理', '岗位CRUD+筛选+结果查看'),
    (1, 'HR_VIEWER', 'HR查看者', '只读权限')
ON CONFLICT DO NOTHING;

-- Super admin user (password: admin123)
INSERT INTO sys_user (id, tenant_id, username, password_hash, real_name, status)
VALUES (1, 1, 'admin', '$2a$10$XZsoOSW/zVWbDnsmxmhK/.jIe71mfLTmEEVYf6rvY57yOMg82cr0a', '系统管理员', 'ACTIVE')
ON CONFLICT (id) DO NOTHING;

-- Assign SUPER_ADMIN role to admin
INSERT INTO sys_user_role (user_id, role_id)
SELECT 1, id FROM sys_role WHERE role_code = 'SUPER_ADMIN'
ON CONFLICT DO NOTHING;

-- Indexes for system tables
CREATE INDEX IF NOT EXISTS idx_user_tenant ON sys_user(tenant_id);
