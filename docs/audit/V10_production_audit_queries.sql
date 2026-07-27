-- ======================================================================
-- 生产数据库只读盘点脚本（E01 数据基线前置条件）
-- 用途：在执行 V10 迁移前，DBA 在生产 PostgreSQL 上只读运行本脚本，
--       回传结果给开发团队，确认 V10 不会与生产 schema 冲突。
-- 安全：全部为 SELECT / 只读，不修改任何数据。
-- 操作：psql -d resume_screener -f docs/audit/V10_production_audit_queries.sql > audit_result.txt
-- ======================================================================

\echo '===== 1. Flyway 历史版本 ====='
SELECT installed_rank, version, description, success, installed_on
FROM flyway_schema_history
ORDER BY installed_rank;

\echo '===== 2. 业务表是否存在（应全部 true） ====='
SELECT to_regclass('public.resumes')           IS NOT NULL AS has_resumes,
       to_regclass('public.job_requirements')   IS NOT NULL AS has_job_requirements,
       to_regclass('public.screening_results') IS NOT NULL AS has_screening_results,
       to_regclass('public.email_import_log')  IS NOT NULL AS has_email_import_log;

\echo '===== 3. resumes 列与类型（与 V10/实体对比） ====='
SELECT column_name, data_type, character_maximum_length, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = 'public' AND table_name = 'resumes'
ORDER BY ordinal_position;

\echo '===== 4. job_requirements 列与类型 ====='
SELECT column_name, data_type, character_maximum_length, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = 'public' AND table_name = 'job_requirements'
ORDER BY ordinal_position;

\echo '===== 5. screening_results 列与类型 ====='
SELECT column_name, data_type, character_maximum_length, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = 'public' AND table_name = 'screening_results'
ORDER BY ordinal_position;

\echo '===== 6. email_import_log 列与类型 ====='
SELECT column_name, data_type, character_maximum_length, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = 'public' AND table_name = 'email_import_log'
ORDER BY ordinal_position;

\echo '===== 7. 行数盘点（迁移影响评估） ====='
SELECT 'resumes'           AS table_name, count(*) FROM resumes
UNION ALL SELECT 'job_requirements',   count(*) FROM job_requirements
UNION ALL SELECT 'screening_results',  count(*) FROM screening_results
UNION ALL SELECT 'email_import_log',   count(*) FROM email_import_log
UNION ALL SELECT 'hr_department',      count(*) FROM hr_department
UNION ALL SELECT 'hr_manpower_plan',   count(*) FROM hr_manpower_plan
UNION ALL SELECT 'hr_recruitment_plan',count(*) FROM hr_recruitment_plan
UNION ALL SELECT 'hr_interview',       count(*) FROM hr_interview
UNION ALL SELECT 'hr_offer',           count(*) FROM hr_offer;

\echo '===== 8. 唯一约束/索引（V10 会 CREATE UNIQUE INDEX IF NOT EXISTS） ====='
SELECT indexname, indexdef
FROM pg_indexes
WHERE schemaname = 'public'
  AND tablename IN ('resumes', 'job_requirements', 'screening_results', 'email_import_log')
ORDER BY tablename, indexname;

\echo '===== 9. 重复列检查（V4 应已清理 plan_year/plan_month） ====='
SELECT table_name, column_name
FROM information_schema.columns
WHERE table_schema = 'public'
  AND column_name IN ('plan_year', 'plan_month', 'year', 'month')
  AND table_name IN ('hr_manpower_plan', 'hr_recruitment_plan')
ORDER BY table_name, column_name;

\echo '===== 10. resumes.lifecycle_status 空值检查（V10 会回填 ACTIVE） ====='
SELECT count(*) AS total,
       count(*) FILTER (WHERE lifecycle_status IS NULL) AS null_lifecycle,
       count(*) FILTER (WHERE deleted_at IS NOT NULL)   AS soft_deleted
FROM resumes;

\echo '===== 11. 集成表（V8/V9，确认存在） ====='
SELECT to_regclass('public.integration_sync_task')      IS NOT NULL AS has_sync_task,
       to_regclass('public.integration_cursor')         IS NOT NULL AS has_cursor,
       to_regclass('public.integration_schedule')       IS NOT NULL AS has_schedule,
       to_regclass('public.external_record_mapping')    IS NOT NULL AS has_mapping,
       to_regclass('public.integration_webhook_inbox')  IS NOT NULL AS has_inbox,
       to_regclass('public.integration_outbox')         IS NOT NULL AS has_outbox,
       to_regclass('public.integration_field_mapping')  IS NOT NULL AS has_field_mapping;

\echo '===== 12. integration_sync_task 是否已有 attempt_count/max_attempts（V9） ====='
SELECT column_name, data_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = 'public' AND table_name = 'integration_sync_task'
  AND column_name IN ('attempt_count', 'max_attempts');

\echo '===== 盘点结束，请将以上输出回传开发团队 ====='
