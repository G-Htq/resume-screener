import hashlib
import os
import subprocess
import tarfile
import tempfile
import unittest
import re
import zlib
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


class DeploymentArtifactTests(unittest.TestCase):
    def test_published_v2_migration_keeps_original_flyway_checksum(self):
        migration = ROOT / "src" / "main" / "resources" / "db" / "migration" / "V2__recruitment_module.sql"
        checksum = 0
        for line in migration.read_text(encoding="utf-8-sig").splitlines():
            checksum = zlib.crc32(line.encode("utf-8"), checksum)
        signed_checksum = checksum if checksum < 2**31 else checksum - 2**32
        self.assertEqual(538912586, signed_checksum)

    def test_v3_backfills_unowned_screening_results_for_existing_installations(self):
        migration = ROOT / "src" / "main" / "resources" / "db" / "migration" / "V3__screening_result_tenant_backfill.sql"
        self.assertTrue(migration.exists())
        text = migration.read_text(encoding="utf-8")
        self.assertIn("UPDATE screening_results", text)
        self.assertIn("SET tenant_id = r.tenant_id", text)
        self.assertIn("sr.resume_id = r.id", text)
        self.assertIn("sr.tenant_id IS NULL", text)
        self.assertIn("to_regclass", text)

    def test_v4_reconciles_legacy_recruitment_year_columns(self):
        migration = ROOT / "src" / "main" / "resources" / "db" / "migration" / "V4__reconcile_recruitment_year_columns.sql"
        self.assertTrue(migration.exists())
        text = migration.read_text(encoding="utf-8")
        for table in ("hr_manpower_plan", "hr_recruitment_plan"):
            self.assertIn(f"public.{table}", text)
            self.assertRegex(text, re.compile(rf"UPDATE {table}.*?plan_year", re.DOTALL))
            self.assertRegex(text, re.compile(rf"UPDATE {table}.*?plan_month", re.DOTALL))
            self.assertIn(f"ALTER TABLE {table} DROP COLUMN IF EXISTS plan_year", text)
            self.assertIn(f"ALTER TABLE {table} DROP COLUMN IF EXISTS plan_month", text)

    def test_v5_adds_durable_mail_parse_queue_columns(self):
        migration = ROOT / "src" / "main" / "resources" / "db" / "migration" / "V5__durable_mail_parse_queue.sql"
        self.assertTrue(migration.exists())
        text = migration.read_text(encoding="utf-8")
        for column in ("provider", "auto_screen", "parse_attempts", "next_attempt_at",
                       "parse_started_at", "parse_completed_at"):
            self.assertIn(f"ADD COLUMN IF NOT EXISTS {column}", text)
        self.assertIn("idx_email_import_parse_queue", text)

    def test_screening_page_surfaces_persisted_results(self):
        page = (ROOT / "frontend" / "src" / "views" / "Screening.vue").read_text(encoding="utf-8")
        self.assertIn("useRouter", page)
        self.assertIn("router.push('/results')", page)
        self.assertRegex(page, re.compile(r"onMounted\(\(\) => \{.*?refreshResults\(\)", re.DOTALL))

    def test_bad_request_is_normalized_once_for_page_level_error_handling(self):
        request = (ROOT / "frontend" / "src" / "api" / "request.ts").read_text(encoding="utf-8")
        self.assertIn("case 400:", request)
        self.assertIn("return Promise.reject(new Error(respData?.error || '请求处理失败'))", request)

    def test_update_script_has_backup_preservation_healthcheck_and_rollback(self):
        script = ROOT / "deploy" / "update-deploy.sh"
        self.assertTrue(script.exists(), "missing deploy/update-deploy.sh")
        text = script.read_text(encoding="utf-8")
        for required in (
            "set -Eeuo pipefail",
            "--install-dir",
            "--archive",
            "uploads/",
            "data/",
            ".env",
            "compose_run config",
            "compose_run up -d",
            "health",
            "rollback",
        ):
            self.assertIn(required, text)

    def test_failed_healthcheck_flows_through_error_trap_for_rollback(self):
        text = (ROOT / "deploy" / "update-deploy.sh").read_text(encoding="utf-8")
        self.assertRegex(
            text,
            re.compile(r"if ! health_check; then.*?false\s*\nfi", re.DOTALL),
            "health check failure must trigger ERR trap instead of exiting directly",
        )

    def test_update_script_preserves_1panel_compose_project_name(self):
        text = (ROOT / "deploy" / "update-deploy.sh").read_text(encoding="utf-8")
        self.assertIn("--project-name", text)
        self.assertIn('docker compose -p "$PROJECT_NAME"', text)
        for command in ("config -q", "build app", "up -d --remove-orphans", "logs --tail=150 app"):
            self.assertIn(f'compose_run {command}', text)

    def test_default_healthcheck_uses_preserved_server_port_and_public_resource(self):
        text = (ROOT / "deploy" / "update-deploy.sh").read_text(encoding="utf-8")
        self.assertIn('server_port="$(read_env_value SERVER_PORT)"', text)
        self.assertIn('HEALTH_URL="http://127.0.0.1:${server_port}/index.html"', text)

        compose = (ROOT / "docker-compose.yml").read_text(encoding="utf-8")
        self.assertIn('SERVER_PORT: ${SERVER_PORT:-8080}', compose)

    def test_package_builder_creates_verified_upload_bundle(self):
        builder = ROOT / "scripts" / "build-deploy-package.ps1"
        self.assertTrue(builder.exists(), "missing scripts/build-deploy-package.ps1")
        with tempfile.TemporaryDirectory() as temp_dir:
            result = subprocess.run(
                [
                    "powershell.exe",
                    "-NoProfile",
                    "-ExecutionPolicy",
                    "Bypass",
                    "-File",
                    str(builder),
                    "-OutputDirectory",
                    temp_dir,
                ],
                cwd=ROOT,
                capture_output=True,
                text=True,
                encoding="utf-8",
            )
            self.assertEqual(0, result.returncode, result.stdout + result.stderr)
            archives = list(Path(temp_dir).glob("resume-screener-*.tar.gz"))
            self.assertEqual(1, len(archives), result.stdout)
            archive = archives[0]
            checksum = archive.with_suffix(archive.suffix + ".sha256")
            self.assertTrue(checksum.exists())
            expected_hash = checksum.read_text(encoding="utf-8").split()[0]
            actual_hash = hashlib.sha256(archive.read_bytes()).hexdigest()
            self.assertEqual(expected_hash.lower(), actual_hash.lower())

            with tarfile.open(archive, "r:gz") as bundle:
                names = {name.replace("\\", "/") for name in bundle.getnames()}
            required = {
                "resume-screener/Dockerfile",
                "resume-screener/docker-compose.yml",
                "resume-screener/.env.example",
                "resume-screener/deploy/update-deploy.sh",
                "resume-screener/Ubuntu自动更新部署教程.md",
            }
            self.assertTrue(required.issubset(names), required - names)
            self.assertFalse(any(name.endswith("/.env") for name in names))
            forbidden_parts = ("/uploads/", "/data/", "/target/", "/node_modules/")
            self.assertFalse(any(part in f"/{name}/" for name in names for part in forbidden_parts))


if __name__ == "__main__":
    unittest.main()
