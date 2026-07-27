-- V8: durable external integration core (tasks, mappings, schedules, inbox and outbox).
CREATE TABLE IF NOT EXISTS integration_sync_task (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    connector_type VARCHAR(40) NOT NULL,
    task_type VARCHAR(50) NOT NULL,
    trigger_type VARCHAR(30) NOT NULL,
    status VARCHAR(30) NOT NULL,
    progress INTEGER NOT NULL DEFAULT 0,
    error_code VARCHAR(80),
    error_message VARCHAR(1000),
    retry_of_task_id BIGINT,
    retry_reason VARCHAR(500),
    next_retry_at TIMESTAMP,
    started_at TIMESTAMP,
    finished_at TIMESTAMP,
    trace_id VARCHAR(64) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_sync_task_tenant_created
    ON integration_sync_task(tenant_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_sync_task_dispatch
    ON integration_sync_task(status, next_retry_at);

CREATE TABLE IF NOT EXISTS external_record_mapping (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    connector_type VARCHAR(40) NOT NULL,
    object_type VARCHAR(40) NOT NULL,
    external_id VARCHAR(200) NOT NULL,
    external_version VARCHAR(200),
    content_hash VARCHAR(64),
    local_type VARCHAR(40) NOT NULL,
    local_id BIGINT NOT NULL,
    tombstone BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_external_record_identity UNIQUE
        (tenant_id, connector_type, object_type, external_id)
);
CREATE INDEX IF NOT EXISTS idx_external_mapping_local
    ON external_record_mapping(tenant_id, local_type, local_id);

CREATE TABLE IF NOT EXISTS integration_schedule (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    connector_type VARCHAR(40) NOT NULL,
    task_type VARCHAR(50) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    interval_seconds INTEGER NOT NULL DEFAULT 300,
    batch_size INTEGER NOT NULL DEFAULT 50,
    overlap_seconds INTEGER NOT NULL DEFAULT 600,
    next_run_at TIMESTAMP,
    locked_by VARCHAR(100),
    locked_until TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_integration_schedule UNIQUE (tenant_id, connector_type, task_type)
);

CREATE TABLE IF NOT EXISTS integration_cursor (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    connector_type VARCHAR(40) NOT NULL,
    object_type VARCHAR(40) NOT NULL,
    cursor_value VARCHAR(500),
    watermark_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_integration_cursor UNIQUE (tenant_id, connector_type, object_type)
);

CREATE TABLE IF NOT EXISTS integration_webhook_inbox (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    connector_type VARCHAR(40) NOT NULL,
    external_event_id VARCHAR(250) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    payload_text TEXT,
    status VARCHAR(30) NOT NULL,
    error_message VARCHAR(1000),
    received_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_integration_webhook_event UNIQUE
        (tenant_id, connector_type, external_event_id)
);
CREATE INDEX IF NOT EXISTS idx_webhook_inbox_status
    ON integration_webhook_inbox(status, received_at);

CREATE TABLE IF NOT EXISTS integration_outbox (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    connector_type VARCHAR(40) NOT NULL,
    event_type VARCHAR(80) NOT NULL,
    aggregate_type VARCHAR(50) NOT NULL,
    aggregate_id BIGINT NOT NULL,
    business_version VARCHAR(100) NOT NULL,
    payload_json TEXT NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    attempts INTEGER NOT NULL DEFAULT 0,
    next_retry_at TIMESTAMP,
    last_error VARCHAR(1000),
    delivered_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_integration_outbox_business UNIQUE
        (tenant_id, connector_type, event_type, aggregate_type, aggregate_id, business_version)
);
CREATE INDEX IF NOT EXISTS idx_integration_outbox_dispatch
    ON integration_outbox(status, next_retry_at);

CREATE TABLE IF NOT EXISTS integration_field_mapping (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    connector_type VARCHAR(40) NOT NULL,
    object_type VARCHAR(40) NOT NULL,
    external_object_id VARCHAR(200) NOT NULL,
    direction VARCHAR(20) NOT NULL,
    mapping_json TEXT NOT NULL,
    mapping_version INTEGER NOT NULL DEFAULT 1,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_integration_field_mapping UNIQUE
        (tenant_id, connector_type, object_type, mapping_version)
);
