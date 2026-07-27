-- ======================================================================
-- V17 Offer 与入职模块（E08）
--
-- 目标：
--   1. 扩展 hr_offer：补全新状态机字段（candidate_position_id、request_id、posting_id、
--      position_id、department_id、employment_type、salary_base、salary_month_count、
--      version、lifecycle_status、created_by 等），与旧字段并存。
--   2. 新建 hr_offer_document：Offer PDF/Word 文档版本管理（每次生成新版本）。
--   3. 新建 hr_offer_delivery：Offer 投递记录（邮件/钉钉/手递），含服务商 messageId。
--   4. 新建 hr_onboarding：入职主表，关联已接受 Offer。
--   5. 新建 hr_onboarding_material：入职材料（身份证/学历/银行卡等），含校验状态。
--
-- 完成标准：
--   - 未批准不可发送（status=APPROVED 才允许 send）
--   - 发送必须存在邮件服务商 messageId（写入 hr_offer_delivery.message_id）
--   - 入职完成正确回写编制 current_count
-- ======================================================================

-- ======================================================================
-- 1. 扩展 hr_offer
-- ======================================================================
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS candidate_position_id BIGINT;
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS request_id BIGINT;
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS posting_id BIGINT;
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS position_id BIGINT;
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS employment_type VARCHAR(20) DEFAULT 'FULL_TIME';
-- 薪酬结构：基数 × 月数 + 福利文本
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS salary_base DECIMAL(12,2);
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS salary_month_count INTEGER;
-- 入职信息
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS expected_entry_date DATE;
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS probation_months INTEGER;
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS work_location VARCHAR(200);
-- 审批与版本
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS approval_instance_id BIGINT;
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS version INTEGER NOT NULL DEFAULT 0;
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS lifecycle_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS sent_message_id VARCHAR(200);
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS expired_at TIMESTAMP;
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS expired_by BIGINT;
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS accepted_at TIMESTAMP;
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS declined_at TIMESTAMP;
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS declined_by BIGINT;
ALTER TABLE hr_offer ADD COLUMN IF NOT EXISTS created_by BIGINT;

CREATE INDEX IF NOT EXISTS idx_offer_tenant_position
    ON hr_offer(tenant_id, position_id);
CREATE INDEX IF NOT EXISTS idx_offer_candidate_position
    ON hr_offer(tenant_id, candidate_position_id);
CREATE INDEX IF NOT EXISTS idx_offer_status
    ON hr_offer(tenant_id, offer_status);

-- ======================================================================
-- 2. hr_offer_document —— Offer 文档版本
--    每次生成 PDF/Word 写入新行，version 递增；prev_version_id 指向上一版本。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_offer_document (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    offer_id          BIGINT NOT NULL,
    version           INTEGER NOT NULL,
    prev_version_id   BIGINT,
    document_type     VARCHAR(20) NOT NULL DEFAULT 'PDF', -- PDF/WORD
    file_name         VARCHAR(500) NOT NULL,
    file_path         VARCHAR(1000) NOT NULL,
    file_hash         VARCHAR(128),
    file_size         BIGINT,
    mime_type         VARCHAR(100),
    generated_by      BIGINT,
    generated_at      TIMESTAMP NOT NULL DEFAULT NOW(),
    template_version  VARCHAR(50),
    payload_snapshot  TEXT,                              -- 生成时的薪酬/福利快照 JSON
    lifecycle_status  VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, offer_id, version)
);
CREATE INDEX IF NOT EXISTS idx_offer_doc_offer ON hr_offer_document(tenant_id, offer_id);

-- ======================================================================
-- 3. hr_offer_delivery —— Offer 投递记录
--    每次投递一行：邮件/钉钉/手递。邮件必须有 message_id（服务商回执）。
--    幂等键：(tenant_id, offer_id, channel, business_version)
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_offer_delivery (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    offer_id          BIGINT NOT NULL,
    channel           VARCHAR(20) NOT NULL,              -- EMAIL/DINGTALK/HANDOVER
    recipient         VARCHAR(500),                      -- 收件人邮箱/钉钉 userId
    message_id        VARCHAR(200),                      -- 服务商消息 ID（EMAIL 必填）
    external_delivery_id VARCHAR(100),                   -- 外部投递 ID
    status            VARCHAR(20) NOT NULL DEFAULT 'SENT', -- SENT/DELIVERED/FAILED/BOUNCED
    sent_at           TIMESTAMP NOT NULL DEFAULT NOW(),
    delivered_at      TIMESTAMP,
    failed_reason     VARCHAR(500),
    business_version  INTEGER NOT NULL DEFAULT 0,        -- 对应 offer.version
    payload_snapshot  TEXT,                              -- 发送内容快照
    sent_by           BIGINT,
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_delivery_offer ON hr_offer_delivery(tenant_id, offer_id);
CREATE INDEX IF NOT EXISTS idx_delivery_message ON hr_offer_delivery(tenant_id, message_id);

-- ======================================================================
-- 4. hr_onboarding —— 入职主表
--    关联已接受 Offer。状态机：PENDING -> IN_PROGRESS -> COMPLETED/NO_SHOW/CANCELLED
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_onboarding (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    offer_id          BIGINT NOT NULL,
    candidate_position_id BIGINT NOT NULL,
    candidate_id      BIGINT NOT NULL,
    position_id       BIGINT,
    department_id     BIGINT,
    employment_type   VARCHAR(20) DEFAULT 'FULL_TIME',
    expected_entry_date DATE,
    actual_entry_date DATE,
    employee_id       BIGINT,                            -- 入职完成后生成的员工 ID
    employee_code     VARCHAR(50),                       -- 员工编码
    status            VARCHAR(20) NOT NULL DEFAULT 'PENDING', -- PENDING/IN_PROGRESS/COMPLETED/NO_SHOW/CANCELLED
    manpower_line_id  BIGINT,                            -- 回写的编制行
    manpower_plan_id  BIGINT,                            -- 回写的编制计划
    completed_at      TIMESTAMP,
    completed_by      BIGINT,
    no_show_at        TIMESTAMP,
    no_show_reason    VARCHAR(500),
    cancelled_at      TIMESTAMP,
    cancelled_reason  VARCHAR(500),
    version           INTEGER NOT NULL DEFAULT 0,
    lifecycle_status  VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by        BIGINT,
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, offer_id)
);
CREATE INDEX IF NOT EXISTS idx_onboarding_tenant ON hr_onboarding(tenant_id);
CREATE INDEX IF NOT EXISTS idx_onboarding_cp ON hr_onboarding(tenant_id, candidate_position_id);

-- ======================================================================
-- 5. hr_onboarding_material —— 入职材料
--    多材料，每种类型一行；verify_status PENDING/VERIFIED/REJECTED。
-- ======================================================================
CREATE TABLE IF NOT EXISTS hr_onboarding_material (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    onboarding_id     BIGINT NOT NULL,
    material_type     VARCHAR(30) NOT NULL,              -- ID_CARD/EDU_CERT/BANK_CARD/HEALTH_CERT/RESIGN_CERT/OTHER
    file_name         VARCHAR(500) NOT NULL,
    file_path         VARCHAR(1000) NOT NULL,
    file_hash         VARCHAR(128),
    file_size         BIGINT,
    mime_type         VARCHAR(100),
    verify_status     VARCHAR(20) NOT NULL DEFAULT 'PENDING', -- PENDING/VERIFIED/REJECTED
    verified_by       BIGINT,
    verified_at       TIMESTAMP,
    reject_reason     VARCHAR(500),
    uploaded_by       BIGINT,
    uploaded_at       TIMESTAMP NOT NULL DEFAULT NOW(),
    version           INTEGER NOT NULL DEFAULT 0,
    lifecycle_status  VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, onboarding_id, material_type)
);
CREATE INDEX IF NOT EXISTS idx_onboarding_material ON hr_onboarding_material(tenant_id, onboarding_id);
