-- V9: finite retry accounting for durable integration tasks.
ALTER TABLE integration_sync_task
    ADD COLUMN IF NOT EXISTS attempt_count INTEGER NOT NULL DEFAULT 0;

ALTER TABLE integration_sync_task
    ADD COLUMN IF NOT EXISTS max_attempts INTEGER NOT NULL DEFAULT 3;
