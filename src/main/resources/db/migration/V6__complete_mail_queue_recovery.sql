-- V6: complete durable mail queue schema added after V5.
-- V5 can be recorded as applied before Hibernate creates email_import_log on a fresh database,
-- so this migration is deliberately idempotent and covers the newly added recovery columns/index.
DO $$
BEGIN
    IF to_regclass('public.email_import_log') IS NOT NULL THEN
        ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS file_path VARCHAR(500);
        ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS provider VARCHAR(50);
        ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS auto_screen BOOLEAN NOT NULL DEFAULT FALSE;
        ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS parse_attempts INT NOT NULL DEFAULT 0;
        ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS next_attempt_at TIMESTAMP;
        ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS parse_started_at TIMESTAMP;
        ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS parse_completed_at TIMESTAMP;

        CREATE INDEX IF NOT EXISTS idx_email_import_parse_queue
            ON email_import_log(import_status, next_attempt_at, message_date, id);
        CREATE INDEX IF NOT EXISTS idx_email_import_manual_review_cleanup
            ON email_import_log(tenant_id, import_status, created_at);
    END IF;
END $$;
