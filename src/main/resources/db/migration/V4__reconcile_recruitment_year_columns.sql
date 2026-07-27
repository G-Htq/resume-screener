-- Remove duplicate columns created by an earlier Hibernate naming mismatch.
-- V2 defines year/month as the canonical columns. Preserve any values that may
-- have reached plan_year/plan_month before dropping those legacy columns.

DO $$
BEGIN
    IF to_regclass('public.hr_manpower_plan') IS NOT NULL THEN
        IF EXISTS (
            SELECT 1 FROM information_schema.columns
            WHERE table_schema = 'public'
              AND table_name = 'hr_manpower_plan'
              AND column_name = 'plan_year'
        ) THEN
            EXECUTE 'UPDATE hr_manpower_plan
                     SET year = COALESCE(year, plan_year)
                     WHERE plan_year IS NOT NULL';
        END IF;

        IF EXISTS (
            SELECT 1 FROM information_schema.columns
            WHERE table_schema = 'public'
              AND table_name = 'hr_manpower_plan'
              AND column_name = 'plan_month'
        ) THEN
            EXECUTE 'UPDATE hr_manpower_plan
                     SET month = COALESCE(month, plan_month)
                     WHERE plan_month IS NOT NULL';
        END IF;

        EXECUTE 'ALTER TABLE hr_manpower_plan DROP COLUMN IF EXISTS plan_year';
        EXECUTE 'ALTER TABLE hr_manpower_plan DROP COLUMN IF EXISTS plan_month';
    END IF;

    IF to_regclass('public.hr_recruitment_plan') IS NOT NULL THEN
        IF EXISTS (
            SELECT 1 FROM information_schema.columns
            WHERE table_schema = 'public'
              AND table_name = 'hr_recruitment_plan'
              AND column_name = 'plan_year'
        ) THEN
            EXECUTE 'UPDATE hr_recruitment_plan
                     SET year = COALESCE(year, plan_year)
                     WHERE plan_year IS NOT NULL';
        END IF;

        IF EXISTS (
            SELECT 1 FROM information_schema.columns
            WHERE table_schema = 'public'
              AND table_name = 'hr_recruitment_plan'
              AND column_name = 'plan_month'
        ) THEN
            EXECUTE 'UPDATE hr_recruitment_plan
                     SET month = COALESCE(month, plan_month)
                     WHERE plan_month IS NOT NULL';
        END IF;

        EXECUTE 'ALTER TABLE hr_recruitment_plan DROP COLUMN IF EXISTS plan_year';
        EXECUTE 'ALTER TABLE hr_recruitment_plan DROP COLUMN IF EXISTS plan_month';
    END IF;
END $$;
