-- Repair results created by parallel screening workers before tenant context propagation was fixed.
-- Business tables are Hibernate-managed and may not exist on a brand-new installation yet.
DO $$
BEGIN
    IF to_regclass('public.screening_results') IS NOT NULL
       AND to_regclass('public.resumes') IS NOT NULL THEN
        UPDATE screening_results sr
        SET tenant_id = r.tenant_id
        FROM resumes r
        WHERE sr.resume_id = r.id
          AND sr.tenant_id IS NULL;
    END IF;
END $$;
