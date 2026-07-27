#!/usr/bin/env bash
set -Eeuo pipefail

PROGRAM_NAME="$(basename "$0")"
ARCHIVE=""
INSTALL_DIR="/opt/resume-screener"
PROJECT_NAME=""
HEALTH_URL=""
HEALTH_ATTEMPTS=60
SKIP_DB_BACKUP=false
KEEP_STAGE=false
STAGE_DIR=""
BACKUP_DIR=""
DEPLOY_STARTED=false
ROLLING_BACK=false

usage() {
  cat <<'EOF'
用法：
  sudo bash update-deploy.sh --archive <部署包.tar.gz> [选项]

选项：
  --archive PATH         必填，resume-screener-*.tar.gz 路径
  --install-dir PATH     安装目录，默认 /opt/resume-screener
  --project-name NAME    Compose 项目名；从 1Panel 编排更新时填写原编排名称
  --health-url URL       健康检查地址；默认读取 .env 的 SERVER_PORT 并访问 /index.html
  --health-attempts N    每 5 秒检查一次，默认 60 次
  --skip-db-backup       跳过 PostgreSQL pg_dump（不推荐）
  --keep-stage           保留临时解压目录，便于排错
  -h, --help             显示帮助

脚本会保留安装目录中的 .env、uploads/、data/，更新失败时自动恢复旧代码并重建旧版本。
EOF
}

log() { printf '[%s] %s\n' "$(date '+%F %T')" "$*"; }
warn() { printf '[%s] 警告：%s\n' "$(date '+%F %T')" "$*" >&2; }
die() { printf '[%s] 错误：%s\n' "$(date '+%F %T')" "$*" >&2; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --archive) ARCHIVE="${2:-}"; shift 2 ;;
    --install-dir) INSTALL_DIR="${2:-}"; shift 2 ;;
    --project-name) PROJECT_NAME="${2:-}"; shift 2 ;;
    --health-url) HEALTH_URL="${2:-}"; shift 2 ;;
    --health-attempts) HEALTH_ATTEMPTS="${2:-}"; shift 2 ;;
    --skip-db-backup) SKIP_DB_BACKUP=true; shift ;;
    --keep-stage) KEEP_STAGE=true; shift ;;
    -h|--help) usage; exit 0 ;;
    *) die "未知参数：$1（使用 --help 查看帮助）" ;;
  esac
done

[[ -n "$ARCHIVE" ]] || die "必须提供 --archive"
[[ -f "$ARCHIVE" ]] || die "部署包不存在：$ARCHIVE"
[[ "$HEALTH_ATTEMPTS" =~ ^[1-9][0-9]*$ ]] || die "--health-attempts 必须是正整数"
[[ -z "$PROJECT_NAME" || "$PROJECT_NAME" =~ ^[a-zA-Z0-9][a-zA-Z0-9_.-]*$ ]] || die "--project-name 格式无效"

ARCHIVE="$(readlink -f "$ARCHIVE")"
INSTALL_DIR="$(readlink -m "$INSTALL_DIR")"
case "$INSTALL_DIR" in
  /|/home|/root|/opt|/usr|/var) die "安装目录过于宽泛：$INSTALL_DIR" ;;
esac

for command_name in docker tar curl sha256sum readlink flock; do
  command -v "$command_name" >/dev/null 2>&1 || die "缺少命令：$command_name"
done
docker compose version >/dev/null 2>&1 || die "需要 Docker Compose v2（docker compose）"

compose_run() {
  if [[ -n "$PROJECT_NAME" ]]; then
    docker compose -p "$PROJECT_NAME" "$@"
  else
    docker compose "$@"
  fi
}

INSTALL_PARENT="$(dirname "$INSTALL_DIR")"
mkdir -p "$INSTALL_PARENT"
exec 9>"$INSTALL_PARENT/.resume-screener-update.lock"
flock -n 9 || die "已有另一个更新任务正在运行"

cleanup() {
  if [[ -n "$STAGE_DIR" && -d "$STAGE_DIR" && "$KEEP_STAGE" != true ]]; then
    rm -rf -- "$STAGE_DIR"
  elif [[ -n "$STAGE_DIR" && -d "$STAGE_DIR" ]]; then
    log "已保留临时目录：$STAGE_DIR"
  fi
}

clear_application_code() {
  local target="$1"
  [[ -d "$target" ]] || return 0
  [[ "$target" == "$INSTALL_DIR" ]] || die "拒绝清理非安装目录：$target"
  find "$target" -mindepth 1 -maxdepth 1 \
    ! -name '.env' ! -name 'uploads' ! -name 'data' \
    -exec rm -rf -- {} +
}

copy_application_code() {
  local source_dir="$1"
  mkdir -p "$INSTALL_DIR"
  tar -C "$source_dir" \
    --exclude='./.env' --exclude='./uploads' --exclude='./data' \
    --exclude='./target' --exclude='./frontend/node_modules' --exclude='./frontend/dist' \
    -cf - . | tar -C "$INSTALL_DIR" -xf -
  mkdir -p "$INSTALL_DIR/uploads" "$INSTALL_DIR/data"
}

read_env_value() {
  local key="$1" env_file="$INSTALL_DIR/.env"
  [[ -f "$env_file" ]] || return 0
  awk -v wanted="$key" '
    /^[[:space:]]*#/ { next }
    index($0, "=") > 0 {
      key = substr($0, 1, index($0, "=") - 1)
      gsub(/^[[:space:]]+|[[:space:]]+$/, "", key)
      if (key == wanted) {
        value = substr($0, index($0, "=") + 1)
        sub(/\r$/, "", value)
        print value
        exit
      }
    }
  ' "$env_file"
}

backup_database() {
  [[ "$SKIP_DB_BACKUP" == true ]] && { warn "已按参数跳过数据库备份"; return 0; }
  if ! command -v pg_dump >/dev/null 2>&1; then
    warn "宿主机未安装 pg_dump，跳过数据库备份；建议安装 postgresql-client 后再更新"
    return 0
  fi
  local db_host db_port db_name db_user db_password
  db_host="$(read_env_value DB_HOST)"; db_host="${db_host:-localhost}"
  db_port="$(read_env_value DB_PORT)"; db_port="${db_port:-5432}"
  db_name="$(read_env_value DB_NAME)"; db_name="${db_name:-resume_screener}"
  db_user="$(read_env_value DB_USER)"; db_user="${db_user:-hr}"
  db_password="$(read_env_value DB_PASSWORD)"
  log "备份 PostgreSQL：$db_name"
  PGPASSWORD="$db_password" pg_dump -h "$db_host" -p "$db_port" -U "$db_user" \
    -Fc "$db_name" > "$BACKUP_DIR/database.dump"
}

health_check() {
  local attempt
  for ((attempt=1; attempt<=HEALTH_ATTEMPTS; attempt++)); do
    if curl -fsS --max-time 5 "$HEALTH_URL" >/dev/null; then
      log "健康检查通过：$HEALTH_URL"
      return 0
    fi
    if (( attempt == 1 || attempt % 6 == 0 )); then
      log "等待服务就绪（$attempt/$HEALTH_ATTEMPTS）..."
    fi
    sleep 5
  done
  return 1
}

rollback() {
  [[ "$ROLLING_BACK" == true ]] && return 1
  ROLLING_BACK=true
  warn "开始 rollback（自动回滚）"
  if [[ -z "$BACKUP_DIR" || ! -f "$BACKUP_DIR/application.tar.gz" ]]; then
    warn "没有可用的旧版本备份，无法自动回滚"
    return 1
  fi
  clear_application_code "$INSTALL_DIR"
  tar -C "$INSTALL_DIR" -xzf "$BACKUP_DIR/application.tar.gz"
  cd "$INSTALL_DIR"
  compose_run config -q
  compose_run build app
  compose_run up -d --remove-orphans
  if health_check; then
    warn "旧版本已恢复，备份位于：$BACKUP_DIR"
    return 0
  fi
  warn "回滚后健康检查仍失败，请执行：cd '$INSTALL_DIR' && docker compose logs --tail=200 app"
  return 1
}

on_error() {
  local exit_code=$? line_no="${1:-unknown}"
  trap - ERR
  warn "更新在第 $line_no 行失败，退出码 $exit_code"
  if [[ "$DEPLOY_STARTED" == true ]]; then rollback || true; fi
  cleanup
  exit "$exit_code"
}
trap 'on_error $LINENO' ERR
trap cleanup EXIT

CHECKSUM_FILE="$ARCHIVE.sha256"
if [[ -f "$CHECKSUM_FILE" ]]; then
  log "校验部署包 SHA256"
  expected_hash="$(awk '{print $1; exit}' "$CHECKSUM_FILE")"
  actual_hash="$(sha256sum "$ARCHIVE" | awk '{print $1}')"
  [[ "$expected_hash" == "$actual_hash" ]] || die "SHA256 校验失败，文件可能未上传完整"
else
  warn "未找到 $CHECKSUM_FILE，跳过完整性校验"
fi

STAGE_DIR="$(mktemp -d "$INSTALL_PARENT/.resume-screener-stage.XXXXXX")"
log "解压部署包到临时目录"
tar -xzf "$ARCHIVE" -C "$STAGE_DIR"
SOURCE_DIR="$STAGE_DIR/resume-screener"
[[ -d "$SOURCE_DIR" ]] || SOURCE_DIR="$STAGE_DIR"
for required_file in Dockerfile docker-compose.yml pom.xml .env.example deploy/update-deploy.sh; do
  [[ -f "$SOURCE_DIR/$required_file" ]] || die "部署包缺少：$required_file"
done

timestamp="$(date '+%Y%m%d-%H%M%S')"
BACKUP_DIR="${INSTALL_DIR}-backups/$timestamp"
mkdir -p "$BACKUP_DIR"

if [[ -d "$INSTALL_DIR" && -f "$INSTALL_DIR/docker-compose.yml" ]]; then
  log "备份当前应用代码到：$BACKUP_DIR"
  tar -C "$INSTALL_DIR" \
    --exclude='./uploads' --exclude='./data' --exclude='./target' \
    --exclude='./frontend/node_modules' --exclude='./frontend/dist' \
    -czf "$BACKUP_DIR/application.tar.gz" .
  backup_database
else
  log "未检测到旧版本，将按首次部署处理"
fi

DEPLOY_STARTED=true
clear_application_code "$INSTALL_DIR"
copy_application_code "$SOURCE_DIR"

if [[ ! -f "$INSTALL_DIR/.env" ]]; then
  cp "$INSTALL_DIR/.env.example" "$INSTALL_DIR/.env"
  chmod 600 "$INSTALL_DIR/.env"
  DEPLOY_STARTED=false
  log "已创建 $INSTALL_DIR/.env。请填写数据库密码后重新执行本命令。"
  exit 2
fi

if [[ -z "$HEALTH_URL" ]]; then
  server_port="$(read_env_value SERVER_PORT)"
  server_port="${server_port:-8080}"
  [[ "$server_port" =~ ^[1-9][0-9]*$ ]] || die ".env 中的 SERVER_PORT 必须是有效端口号"
  HEALTH_URL="http://127.0.0.1:${server_port}/index.html"
fi
log "健康检查地址：$HEALTH_URL"

cd "$INSTALL_DIR"
log "校验 Docker Compose 配置"
compose_run config -q
log "构建新镜像"
compose_run build app
log "启动/更新容器"
compose_run up -d --remove-orphans

if ! health_check; then
  compose_run logs --tail=150 app || true
  warn "新版本健康检查失败"
  false
fi

DEPLOY_STARTED=false
compose_run ps
log "更新部署成功"
log "代码/数据库备份（如已执行）：$BACKUP_DIR"
log "访问地址：http://<Ubuntu虚拟机IP>:${server_port:-请按实际端口}"
