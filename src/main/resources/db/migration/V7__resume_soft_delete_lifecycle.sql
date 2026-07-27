-- V7: resume soft-delete lifecycle and trash support.
-- Idempotent for existing production databases; H2 dev uses Hibernate ddl-auto update.
DO $$
BEGIN
    IF to_regclass('public.resumes') IS NOT NULL THEN
        ALTER TABLE resumes ADD COLUMN IF NOT EXISTS lifecycle_status VARCHAR(20) DEFAULT 'ACTIVE';
        ALTER TABLE resumes ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP;
        ALTER TABLE resumes ADD COLUMN IF NOT EXISTS deleted_by BIGINT;
        ALTER TABLE resumes ADD COLUMN IF NOT EXISTS delete_reason VARCHAR(500);

        UPDATE resumes SET lifecycle_status = 'ACTIVE' WHERE lifecycle_status IS NULL;
        ALTER TABLE resumes ALTER COLUMN lifecycle_status SET DEFAULT 'ACTIVE';
        ALTER TABLE resumes ALTER COLUMN lifecycle_status SET NOT NULL;

        CREATE INDEX IF NOT EXISTS idx_resume_tenant_lifecycle_deleted
            ON resumes(tenant_id, lifecycle_status, deleted_at);
    END IF;
END $$;
