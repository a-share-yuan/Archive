#!/usr/bin/env bash
# 会计档案管理系统 · 恢复脚本（数据库 + 档案文件 + 取证包）
#
# 安全约定：
#   - 必须先停后端服务（8096），避免恢复期间继续写入；
#   - 默认只演练不覆盖（dry-run）：加 --execute 才真正写库/覆盖目录；
#   - 恢复前自动把当前 database 做一份 SQL 快照到 /tmp（仅当有 mysqldump 权限）。
#
# 用法：
#   bash restore-archive.sh /opt/archive/backups/archive-runs/archive-backup-YYYYMMDD-HHMMSS
#   bash restore-archive.sh <备份目录> --execute
set -euo pipefail

if [ $# -lt 1 ]; then
  echo "用法: $0 <备份目录> [--execute]" >&2
  exit 2
fi
BACKUP_DIR="$1"
MODE="${2:-dry-run}"

ENV_FILE="${ARCHIVE_ENV_FILE:-/opt/archive/.env}"
if [ -f "$ENV_FILE" ]; then
  set -a
  # shellcheck disable=SC1090
  . "$ENV_FILE"
  set +a
fi

DB_URL="${ARCHIVE_DB_URL:-}"
if [ -z "${MYSQL_HOST:-}" ] && [ -n "$DB_URL" ]; then
  hostport="${DB_URL#jdbc:mysql://}"; hostport="${hostport%%/*}"
  dbpart="${DB_URL#jdbc:mysql://*/}"; MYSQL_DATABASE="${MYSQL_DATABASE:-${dbpart%%\?*}}"
  MYSQL_HOST="${hostport%%:*}"; [ "$hostport" != "$MYSQL_HOST" ] && MYSQL_PORT="${MYSQL_PORT:-${hostport##*:}}"
fi
MYSQL_HOST="${MYSQL_HOST:-127.0.0.1}"
MYSQL_PORT="${MYSQL_PORT:-3306}"
MYSQL_USER="${MYSQL_USER:-${ARCHIVE_DB_USERNAME:-root}}"
MYSQL_PASSWORD="${MYSQL_PASSWORD:-${ARCHIVE_DB_PASSWORD:-}}"
MYSQL_DATABASE="${MYSQL_DATABASE:-fssc_archive}"
FILES_DIR="${ARCHIVE_FILES_DIR:-/opt/archive/data/archive-files}"
EVIDENCE_DIR="${ARCHIVE_EVIDENCE_DIR:-/opt/archive/data/evidence}"

log() { printf '[%s] %s\n' "$(date '+%F %T')" "$*"; }
[ -d "$BACKUP_DIR" ] || { echo "备份目录不存在：$BACKUP_DIR" >&2; exit 1; }
[ -f "$BACKUP_DIR/SHA256SUMS" ] || { echo "缺少 SHA256SUMS：$BACKUP_DIR" >&2; exit 1; }

log "校验备份完整性：$BACKUP_DIR"
(cd "$BACKUP_DIR" && sha256sum -c SHA256SUMS)

if [ "$MODE" != "--execute" ]; then
  log "dry-run：校验通过。以下动作需要 --execute 才会执行："
  log "  - 恢复数据库 $MYSQL_DATABASE@$MYSQL_HOST:$MYSQL_PORT（先自动快照当前库到 /tmp）"
  log "  - 恢复档案文件到 $FILES_DIR"
  log "  - 恢复取证包到 $EVIDENCE_DIR"
  exit 0
fi

if command -v systemctl >/dev/null 2>&1; then
  if systemctl is-active --quiet accounting-archive 2>/dev/null; then
    echo "检测到 accounting-archive 服务仍在运行，请先停止服务再恢复" >&2
    exit 3
  fi
fi

export MYSQL_PWD="$MYSQL_PASSWORD"
SAFETY="/tmp/archive-pre-restore-$(date +%Y%m%d-%H%M%S).sql.gz"
log "恢复前快照当前库到 $SAFETY"
mysqldump -h "$MYSQL_HOST" -P "$MYSQL_PORT" -u "$MYSQL_USER" \
  --single-transaction --routines --triggers --hex-blob \
  --default-character-set=utf8mb4 "$MYSQL_DATABASE" | gzip -c > "$SAFETY"

log "恢复数据库（safety 快照：$SAFETY）"
gunzip -c "$BACKUP_DIR/database.sql.gz" | mysql -h "$MYSQL_HOST" -P "$MYSQL_PORT" -u "$MYSQL_USER" \
  --default-character-set=utf8mb4 "$MYSQL_DATABASE"
unset MYSQL_PWD

if [ -s "$BACKUP_DIR/archive-files.tar.gz" ]; then
  log "恢复档案文件目录"
  mkdir -p "$(dirname "$FILES_DIR")"
  tar -C "$(dirname "$FILES_DIR")" -xzf "$BACKUP_DIR/archive-files.tar.gz"
else
  log "跳过空的 archive-files.tar.gz"
fi

if [ -s "$BACKUP_DIR/evidence.tar.gz" ]; then
  log "恢复取证包目录"
  mkdir -p "$(dirname "$EVIDENCE_DIR")"
  tar -C "$(dirname "$EVIDENCE_DIR")" -xzf "$BACKUP_DIR/evidence.tar.gz"
else
  log "跳过空的 evidence.tar.gz"
fi

log "恢复完成。请启动服务并执行验收："
log "  curl -s http://127.0.0.1:8096/api/health"
log "  核对表数量/档案卷数/附件抽样哈希，并抽 1 卷执行【完整性校验】与【四性检测】"
