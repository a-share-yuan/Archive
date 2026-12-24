#!/usr/bin/env bash
# 会计档案管理系统 · 备份脚本（数据库 + 档案文件 + 取证包 + SHA-256 清单）
# 目标：满足 3-2-1 策略中的“至少 1 份异地/异介质副本”：本脚本产出单次目录，
#       再由 BACKUP_RSYNC_TARGET 同步到对象存储/NAS/异机。
#
# 环境变量（均可写在 /opt/archive/.env 里，由脚本自动加载）：
#   MYSQL_HOST / MYSQL_PORT / MYSQL_USER / MYSQL_PASSWORD / MYSQL_DATABASE
#     缺省从 ARCHIVE_DB_URL（jdbc:mysql://host:port/db?...）与 ARCHIVE_DB_USERNAME / ARCHIVE_DB_PASSWORD 推导
#   ARCHIVE_FILES_DIR    档案落盘目录，默认 /opt/archive/data/archive-files
#   ARCHIVE_EVIDENCE_DIR 取证包目录，默认 /opt/archive/data/evidence
#   ARCHIVE_BACKUP_DIR   备份根目录，默认 /opt/archive/backups/archive-runs
#   BACKUP_KEEP_DAYS     本地保留天数，默认 30
#   BACKUP_RSYNC_TARGET  可选：rsync 目标（如 backup@10.0.0.8:/data/archive-backup/），成功后才算远程副本完成
#
# 用法：bash backup-archive.sh
set -euo pipefail

ENV_FILE="${ARCHIVE_ENV_FILE:-/opt/archive/.env}"
if [ -f "$ENV_FILE" ]; then
  set -a
  # shellcheck disable=SC1090
  . "$ENV_FILE"
  set +a
fi

DB_URL="${ARCHIVE_DB_URL:-}"
if [ -z "${MYSQL_HOST:-}" ] && [ -n "$DB_URL" ]; then
  # jdbc:mysql://host:port/db?params
  hostport="${DB_URL#jdbc:mysql://}"
  hostport="${hostport%%/*}"
  dbpart="${DB_URL#jdbc:mysql://*/}"
  MYSQL_DATABASE="${MYSQL_DATABASE:-${dbpart%%\?*}}"
  MYSQL_HOST="${hostport%%:*}"
  if [ "$hostport" != "$MYSQL_HOST" ]; then
    MYSQL_PORT="${MYSQL_PORT:-${hostport##*:}}"
  fi
fi

MYSQL_HOST="${MYSQL_HOST:-127.0.0.1}"
MYSQL_PORT="${MYSQL_PORT:-3306}"
MYSQL_USER="${MYSQL_USER:-${ARCHIVE_DB_USERNAME:-root}}"
MYSQL_PASSWORD="${MYSQL_PASSWORD:-${ARCHIVE_DB_PASSWORD:-}}"
MYSQL_DATABASE="${MYSQL_DATABASE:-fssc_archive}"
FILES_DIR="${ARCHIVE_FILES_DIR:-/opt/archive/data/archive-files}"
EVIDENCE_DIR="${ARCHIVE_EVIDENCE_DIR:-/opt/archive/data/evidence}"
BACKUP_ROOT="${ARCHIVE_BACKUP_DIR:-/opt/archive/backups/archive-runs}"
KEEP_DAYS="${BACKUP_KEEP_DAYS:-30}"
STAMP="$(date +%Y%m%d-%H%M%S)"
OUT="$BACKUP_ROOT/archive-backup-$STAMP"

mkdir -p "$OUT"
log() { printf '[%s] %s\n' "$(date '+%F %T')" "$*"; }

log "备份目标目录：$OUT"
log "1/5 导出数据库 $MYSQL_DATABASE@$MYSQL_HOST:$MYSQL_PORT"
export MYSQL_PWD="$MYSQL_PASSWORD"
mysqldump -h "$MYSQL_HOST" -P "$MYSQL_PORT" -u "$MYSQL_USER" \
  --single-transaction --routines --triggers --hex-blob \
  --default-character-set=utf8mb4 "$MYSQL_DATABASE" \
  | gzip -c > "$OUT/database.sql.gz"
unset MYSQL_PWD

log "2/5 归档档案文件目录"
if [ -d "$FILES_DIR" ]; then
  tar -C "$(dirname "$FILES_DIR")" -czf "$OUT/archive-files.tar.gz" "$(basename "$FILES_DIR")"
else
  log "  跳过：档案目录不存在 $FILES_DIR"
  : > "$OUT/archive-files.tar.gz"
fi

log "3/5 归档取证包目录"
if [ -d "$EVIDENCE_DIR" ]; then
  tar -C "$(dirname "$EVIDENCE_DIR")" -czf "$OUT/evidence.tar.gz" "$(basename "$EVIDENCE_DIR")"
else
  log "  跳过：取证包目录不存在 $EVIDENCE_DIR"
  : > "$OUT/evidence.tar.gz"
fi

log "4/5 生成 SHA-256 清单并自检"
(
  cd "$OUT"
  sha256sum database.sql.gz archive-files.tar.gz evidence.tar.gz > SHA256SUMS
  sha256sum -c SHA256SUMS >/dev/null
)
cat > "$OUT/BACKUP-INFO.txt" <<EOF
backup_time=$STAMP
database=$MYSQL_DATABASE
db_host=$MYSQL_HOST:$MYSQL_PORT
files_dir=$FILES_DIR
evidence_dir=$EVIDENCE_DIR
keep_days=$KEEP_DAYS
EOF

log "5/5 清理超过 ${KEEP_DAYS} 天的本地备份"
find "$BACKUP_ROOT" -maxdepth 1 -type d -name 'archive-backup-*' -mtime "+$KEEP_DAYS" -print -exec rm -rf {} + || true

if [ -n "${BACKUP_RSYNC_TARGET:-}" ]; then
  log "同步异地/异介质副本：$BACKUP_RSYNC_TARGET"
  rsync -a --delete "$OUT/" "$BACKUP_RSYNC_TARGET"
  log "异地副本完成"
else
  log "提示：未设置 BACKUP_RSYNC_TARGET，仅完成本机副本（不满足 3-2-1 的异地要求）"
fi

log "备份完成：$OUT"
