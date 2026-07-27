-- ======================================================================
-- V18 元数据权限模块（E09）
--
-- 目标：
--   1. 字段中心：field_definition（对象、字段编码、类型、系统字段、启停）
--      + field_version（名称、顺序、必填、显示、编辑、默认值、校验）
--      + field_option（枚举选项）
--   2. RBAC+ABAC：field_permission（角色、数据范围、可见、可编辑、脱敏）
--   3. 外部映射：field_mapping（连接器、外部字段、方向、转换器）
--   4. 扩展值：field_value（对象扩展值，PostgreSQL 使用 JSONB；H2 用 TEXT）
--   5. 审计：field_change_log（字段定义/版本/权限/值的变更）
--
-- 完成标准：
--   - 字段编码发布后不可修改
--   - 被引用的字段禁止删除，只能停用
--   - 动态字段和字段权限生效
-- ======================================================================

-- ======================================================================
-- 1. field_definition —— 字段定义
--    字段编码发布后不可修改；status: DRAFT/PUBLISHED/DEPRECATED
--    is_system=TRUE 表示系统内置字段，不可删除
-- ======================================================================
CREATE TABLE IF NOT EXISTS field_definition (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    object_type       VARCHAR(50) NOT NULL,              -- CANDIDATE/RESUME/POSITION/RECRUITMENT_REQUEST 等
    field_code        VARCHAR(100) NOT NULL,             -- 字段编码（如 candidate_source）
    field_type        VARCHAR(30) NOT NULL,              -- STRING/NUMBER/DATE/DATETIME/BOOLEAN/ENUM/JSON/REFERENCE
    is_system         BOOLEAN NOT NULL DEFAULT FALSE,    -- 系统内置字段
    status            VARCHAR(20) NOT NULL DEFAULT 'DRAFT', -- DRAFT/PUBLISHED/DEPRECATED
    current_version_id BIGINT,                           -- 当前生效版本 ID
    description       VARCHAR(500),
    created_by        BIGINT,
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, object_type, field_code)
);
CREATE INDEX IF NOT EXISTS idx_field_def_tenant_object ON field_definition(tenant_id, object_type);
CREATE INDEX IF NOT EXISTS idx_field_def_status ON field_definition(tenant_id, status);

-- ======================================================================
-- 2. field_version —— 字段版本
--    每次发布字段定义生成新版本；version 递增；prev_version_id 链。
-- ======================================================================
CREATE TABLE IF NOT EXISTS field_version (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    field_id          BIGINT NOT NULL,
    version           INTEGER NOT NULL,
    prev_version_id   BIGINT,
    display_name      VARCHAR(200) NOT NULL,             -- 显示名称
    sort_order        INTEGER NOT NULL DEFAULT 0,        -- 显示顺序
    is_required       BOOLEAN NOT NULL DEFAULT FALSE,    -- 是否必填
    is_displayed      BOOLEAN NOT NULL DEFAULT TRUE,     -- 是否显示
    is_editable       BOOLEAN NOT NULL DEFAULT TRUE,     -- 是否可编辑
    default_value     VARCHAR(1000),                     -- 默认值
    validation_rule   VARCHAR(1000),                     -- 校验规则（正则/表达式）
    placeholder       VARCHAR(500),                      -- 占位提示
    help_text         VARCHAR(1000),                     -- 帮助文本
    published_at      TIMESTAMP,                         -- 发布时间（NULL 表示草稿版本）
    published_by      BIGINT,
    created_by        BIGINT,
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, field_id, version)
);
CREATE INDEX IF NOT EXISTS idx_field_ver_field ON field_version(tenant_id, field_id);

-- ======================================================================
-- 3. field_option —— 枚举选项
--    每个枚举字段对应多个选项；sort_order 控制顺序。
-- ======================================================================
CREATE TABLE IF NOT EXISTS field_option (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    field_id          BIGINT NOT NULL,
    option_code       VARCHAR(100) NOT NULL,             -- 选项编码
    option_label      VARCHAR(200) NOT NULL,             -- 选项显示文本
    sort_order        INTEGER NOT NULL DEFAULT 0,
    is_active         BOOLEAN NOT NULL DEFAULT TRUE,     -- 启停
    parent_option_id  BIGINT,                            -- 父选项 ID（级联）
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, field_id, option_code)
);
CREATE INDEX IF NOT EXISTS idx_field_opt_field ON field_option(tenant_id, field_id);

-- ======================================================================
-- 4. field_permission —— 字段权限（RBAC+ABAC）
--    角色码：SUPER_ADMIN/TENANT_ADMIN/HR_MANAGER/HR_VIEWER 等
--    data_scope：SELF/DEPT/DEPT_AND_SUB/ALL
--    can_view/can_edit：是否可看/可改
--    mask_strategy：脱敏策略 NONE/MASK_PHONE/MASK_EMAIL/MASK_ID_CARD/MASK_FULL
-- ======================================================================
CREATE TABLE IF NOT EXISTS field_permission (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    field_id          BIGINT NOT NULL,
    role_code         VARCHAR(50) NOT NULL,              -- 角色码
    data_scope        VARCHAR(30) NOT NULL DEFAULT 'ALL', -- SELF/DEPT/DEPT_AND_SUB/ALL
    can_view          BOOLEAN NOT NULL DEFAULT TRUE,
    can_edit          BOOLEAN NOT NULL DEFAULT FALSE,
    mask_strategy     VARCHAR(30) NOT NULL DEFAULT 'NONE', -- 脱敏策略
    priority          INTEGER NOT NULL DEFAULT 0,        -- 优先级（多规则匹配时取最高）
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, field_id, role_code, data_scope)
);
CREATE INDEX IF NOT EXISTS idx_field_perm_field ON field_permission(tenant_id, field_id);
CREATE INDEX IF NOT EXISTS idx_field_perm_role ON field_permission(tenant_id, role_code);

-- ======================================================================
-- 5. field_mapping —— 外部字段映射
--    连接器（JDY/DINGTALK）与本地字段的映射关系。
--    direction：INBOUND/OUTBOUND/BIDIRECTIONAL
--    transformer：转换器标识（如 DATE_FORMATTER/ENUM_MAPPER）
-- ======================================================================
CREATE TABLE IF NOT EXISTS field_mapping (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    field_id          BIGINT NOT NULL,
    connector_type    VARCHAR(30) NOT NULL,              -- JDY/DINGTALK
    external_field    VARCHAR(200) NOT NULL,             -- 外部字段路径（如 formWidgets[0].fields[2].id）
    external_label    VARCHAR(200),                      -- 外部字段名称
    direction         VARCHAR(20) NOT NULL DEFAULT 'INBOUND', -- INBOUND/OUTBOUND/BIDIRECTIONAL
    transformer       VARCHAR(100),                      -- 转换器标识
    transformer_config TEXT,                              -- 转换器配置 JSON
    is_active         BOOLEAN NOT NULL DEFAULT TRUE,
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, field_id, connector_type, external_field, direction)
);
CREATE INDEX IF NOT EXISTS idx_field_map_field ON field_mapping(tenant_id, field_id);
CREATE INDEX IF NOT EXISTS idx_field_map_connector ON field_mapping(tenant_id, connector_type);

-- ======================================================================
-- 6. field_value —— 对象扩展值
--    存储动态字段的值。每对象每字段一行（单值）。
--    PostgreSQL 可使用 JSONB，H2 用 TEXT。
--    value_text：字符串值；value_number：数值；value_date：日期；value_json：JSON 复杂值
-- ======================================================================
CREATE TABLE IF NOT EXISTS field_value (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    field_id          BIGINT NOT NULL,
    object_type       VARCHAR(50) NOT NULL,              -- 冗余，便于查询
    object_id         BIGINT NOT NULL,                   -- 业务对象 ID
    value_text        VARCHAR(4000),                     -- 字符串/枚举值
    value_number      DECIMAL(20,4),                     -- 数值
    value_date        DATE,                              -- 日期
    value_boolean     BOOLEAN,                           -- 布尔
    value_json        TEXT,                              -- JSON 复杂值（H2 兼容）
    version           INTEGER NOT NULL DEFAULT 0,
    created_by        BIGINT,
    created_at        TIMESTAMP DEFAULT NOW(),
    updated_at        TIMESTAMP DEFAULT NOW(),
    UNIQUE(tenant_id, field_id, object_id)
);
CREATE INDEX IF NOT EXISTS idx_field_val_object ON field_value(tenant_id, object_type, object_id);
CREATE INDEX IF NOT EXISTS idx_field_val_field ON field_value(tenant_id, field_id);

-- ======================================================================
-- 7. field_change_log —— 字段变更审计（append-only）
--    entity_type：DEFINITION/VERSION/PERMISSION/MAPPING/VALUE
--    action：CREATE/UPDATE/PUBLISH/DEPRECATE/DELETE
-- ======================================================================
CREATE TABLE IF NOT EXISTS field_change_log (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT NOT NULL,
    entity_type       VARCHAR(30) NOT NULL,              -- DEFINITION/VERSION/PERMISSION/MAPPING/VALUE
    entity_id         BIGINT NOT NULL,
    field_id          BIGINT,                             -- 关联字段（值变更时记录）
    action            VARCHAR(30) NOT NULL,              -- CREATE/UPDATE/PUBLISH/DEPRECATE/DELETE
    from_snapshot     TEXT,                              -- 变更前快照 JSON
    to_snapshot       TEXT,                              -- 变更后快照 JSON
    operated_by       BIGINT,
    operated_at       TIMESTAMP NOT NULL DEFAULT NOW(),
    created_at        TIMESTAMP DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_field_log_tenant ON field_change_log(tenant_id);
CREATE INDEX IF NOT EXISTS idx_field_log_entity ON field_change_log(tenant_id, entity_type, entity_id);
CREATE INDEX IF NOT EXISTS idx_field_log_field ON field_change_log(tenant_id, field_id);
