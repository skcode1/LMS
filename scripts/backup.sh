#!/usr/bin/env bash
set -euo pipefail

BACKUP_DIR="${BACKUP_DIR:-./backups}"
BACKUP_RETENTION_DAYS="${BACKUP_RETENTION_DAYS:-7}"
MYSQL_CONTAINER="${MYSQL_CONTAINER:-lms_mysql}"
REDIS_CONTAINER="${REDIS_CONTAINER:-lms_redis}"
DB_NAME="${DB_NAME:-logistics}"
DB_USERNAME="${DB_USERNAME:-logistics}"
DB_PASSWORD="${DB_PASSWORD:-logistics}"

TIMESTAMP="$(date -u +%Y%m%dT%H%M%SZ)"
TARGET_DIR="${BACKUP_DIR}/${TIMESTAMP}"
MYSQL_ARCHIVE="${TARGET_DIR}/mysql_${DB_NAME}_${TIMESTAMP}.sql.gz"
REDIS_ARCHIVE="${TARGET_DIR}/redis_dump_${TIMESTAMP}.rdb.gz"
REDIS_TMP_RDB="${TARGET_DIR}/dump.rdb"

mkdir -p "${TARGET_DIR}"

echo "[$(date -u +%FT%TZ)] Starting backup into ${TARGET_DIR}"

# 1. Consistent MySQL logical dump + gzip + SHA-256 checksum
docker exec -e MYSQL_PWD="${DB_PASSWORD}" "${MYSQL_CONTAINER}" \
  mysqldump \
  --single-transaction \
  --routines \
  --triggers \
  --no-tablespaces \
  -u"${DB_USERNAME}" \
  "${DB_NAME}" | gzip -9 > "${MYSQL_ARCHIVE}"

(
  cd "${TARGET_DIR}"
  sha256sum "$(basename "${MYSQL_ARCHIVE}")" > "$(basename "${MYSQL_ARCHIVE}").sha256"
)
echo "[$(date -u +%FT%TZ)] MySQL backup complete: ${MYSQL_ARCHIVE}"

# 2. Trigger Redis BGSAVE, wait for completion, copy RDB + gzip + SHA-256 checksum
BEFORE_SAVE="$(docker exec "${REDIS_CONTAINER}" redis-cli LASTSAVE | tr -d '\r')"
docker exec "${REDIS_CONTAINER}" redis-cli BGSAVE >/dev/null

WAIT_SECONDS=0
MAX_WAIT_SECONDS=60
while true; do
  AFTER_SAVE="$(docker exec "${REDIS_CONTAINER}" redis-cli LASTSAVE | tr -d '\r')"
  if [[ "${AFTER_SAVE}" != "${BEFORE_SAVE}" ]]; then
    break
  fi
  if (( WAIT_SECONDS >= MAX_WAIT_SECONDS )); then
    echo "ERROR: Redis BGSAVE did not complete within ${MAX_WAIT_SECONDS}s" >&2
    exit 1
  fi
  sleep 1
  ((WAIT_SECONDS++))
done

docker cp "${REDIS_CONTAINER}:/data/dump.rdb" "${REDIS_TMP_RDB}"
gzip -9 -c "${REDIS_TMP_RDB}" > "${REDIS_ARCHIVE}"
rm -f "${REDIS_TMP_RDB}"

(
  cd "${TARGET_DIR}"
  sha256sum "$(basename "${REDIS_ARCHIVE}")" > "$(basename "${REDIS_ARCHIVE}").sha256"
)
echo "[$(date -u +%FT%TZ)] Redis backup complete: ${REDIS_ARCHIVE}"

# 3. Prune backups older than retention window
find "${BACKUP_DIR}" -mindepth 1 -maxdepth 2 -type f -mtime +"${BACKUP_RETENTION_DAYS}" -delete
find "${BACKUP_DIR}" -mindepth 1 -maxdepth 1 -type d -empty -delete

echo "[$(date -u +%FT%TZ)] Backup finished successfully (retention=${BACKUP_RETENTION_DAYS}d)"
