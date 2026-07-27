-- Persist mail parse jobs so large inboxes do not overflow an in-memory
-- executor queue and queued work survives application restarts.
DO $$
BEGIN
    IF to_regclass('public.email_import_log') IS NOT NULL THEN
        EXECUTE 'ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS provider VARCHAR(50)';
        EXECUTE 'ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS auto_screen BOOLEAN NOT NULL DEFAULT FALSE';
        EXECUTE 'ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS parse_attempts INT NOT NULL DEFAULT 0';
        EXECUTE 'ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS next_attempt_at TIMESTAMP';
        EXECUTE 'ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS parse_started_at TIMESTAMP';
        EXECUTE 'ALTER TABLE email_import_log ADD COLUMN IF NOT EXISTS parse_completed_at TIMESTAMP';
        EXECUTE 'CREATE INDEX IF NOT EXISTS idx_email_import_parse_queue
                 ON email_import_log(import_status, next_attempt_at, message_date, id)';
    END IF;
END $$;
