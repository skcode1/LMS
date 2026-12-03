#!/usr/bin/env bash
set -euo pipefail

MYSQL_CONTAINER="${MYSQL_CONTAINER:-lms_mysql}"
REDIS_CONTAINER="${REDIS_CONTAINER:-lms_redis}"
BACKEND_CONTAINER="${BACKEND_CONTAINER:-lms_backend}"
MANAGEMENT_PORT="${MANAGEMENT_PORT:-8081}"
DB_NAME="${DB_NAME:-logistics}"
DB_USERNAME="${DB_USERNAME:-logistics}"
DB_PASSWORD="${DB_PASSWORD:-logistics}"
HEALTH_URL="${HEALTH_URL:-http://localhost:${MANAGEMENT_PORT}/actuator/health}"
CUSTOM_HEALTH_URL=false

MYSQL_ARCHIVE=""
REDIS_ARCHIVE=""
AUTO_CONFIRM=false

usage() {
  cat <<EOF
Usage: $0 --mysql <mysql_backup.sql.gz> [--redis <redis_dump.rdb.gz>] [--health-url <url>] [--yes]

Options:
  --mysql       Path to gzipped MySQL dump (.sql.gz) with matching .sha256 file (required)
  --redis       Optional path to gzipped Redis RDB (.rdb.gz) with matching .sha256 file
  --health-url  Backend Actuator health endpoint to verify after restore (default: ${HEALTH_URL})
  --yes         Skip interactive confirmation prompt
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --mysql)
      MYSQL_ARCHIVE="${2:-}"
      shift 2
      ;;
    --redis)
      REDIS_ARCHIVE="${2:-}"
      shift 2
      ;;
    --health-url)
      HEALTH_URL="${2:-}"
      CUSTOM_HEALTH_URL=true
      shift 2
      ;;
    --yes)
      AUTO_CONFIRM=true
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "Unknown option: $1" >&2
      usage
      exit 1
      ;;
  esac
done

if [[ -z "${MYSQL_ARCHIVE}" || ! -f "${MYSQL_ARCHIVE}" ]]; then
  echo "ERROR: --mysql backup file is required and must exist" >&2
  usage
  exit 1
fi

verify_checksum() {
  local archive="$1"
  local checksum_file="${archive}.sha256"
  if [[ ! -f "${checksum_file}" ]]; then
    echo "ERROR: Missing checksum file: ${checksum_file}" >&2
    exit 1
  fi
  (
    cd "$(dirname "${archive}")"
    sha256sum -c "$(basename "${checksum_file}")"
  )
}

echo "Verifying MySQL backup checksum..."
verify_checksum "${MYSQL_ARCHIVE}"

if [[ -n "${REDIS_ARCHIVE}" ]]; then
  if [[ ! -f "${REDIS_ARCHIVE}" ]]; then
    echo "ERROR: Redis archive not found: ${REDIS_ARCHIVE}" >&2
    exit 1
  fi
  echo "Verifying Redis backup checksum..."
  verify_checksum "${REDIS_ARCHIVE}"
fi

if [[ "${AUTO_CONFIRM}" != "true" ]]; then
  read -r -p "This will overwrite MySQL (${DB_NAME}) data${REDIS_ARCHIVE:+ and Redis RDB}. Continue? [y/N] " REPLY
  if [[ ! "${REPLY}" =~ ^[Yy]$ ]]; then
    echo "Restore aborted."
    exit 1
  fi
fi

echo "[$(date -u +%FT%TZ)] Restoring MySQL database '${DB_NAME}' into ${MYSQL_CONTAINER}..."
gunzip -c "${MYSQL_ARCHIVE}" | docker exec -i -e MYSQL_PWD="${DB_PASSWORD}" "${MYSQL_CONTAINER}" \
  mysql -u"${DB_USERNAME}" "${DB_NAME}"
echo "[$(date -u +%FT%TZ)] MySQL restore complete."

if [[ -n "${REDIS_ARCHIVE}" ]]; then
  echo "[$(date -u +%FT%TZ)] Restoring Redis RDB into ${REDIS_CONTAINER}..."
  TMP_RDB="$(mktemp /tmp/lms_restore_XXXXXX.rdb)"
  trap 'rm -f "${TMP_RDB}"' EXIT
  gunzip -c "${REDIS_ARCHIVE}" > "${TMP_RDB}"
  docker stop "${REDIS_CONTAINER}" >/dev/null
  docker cp "${TMP_RDB}" "${REDIS_CONTAINER}:/data/dump.rdb"
  docker start "${REDIS_CONTAINER}" >/dev/null
  echo "[$(date -u +%FT%TZ)] Redis restore complete."
fi

echo "[$(date -u +%FT%TZ)] Verifying backend health at ${HEALTH_URL}..."
for attempt in $(seq 1 12); do
  if [[ "${CUSTOM_HEALTH_URL}" == "true" ]]; then
    if curl -sf "${HEALTH_URL}" | grep -q '"status":"UP"'; then
      echo "[$(date -u +%FT%TZ)] Post-restore health verification PASSED."
      exit 0
    fi
  elif docker exec "${BACKEND_CONTAINER}" curl -sf "${HEALTH_URL}" | grep -q '"status":"UP"'; then
    echo "[$(date -u +%FT%TZ)] Post-restore health verification PASSED."
    exit 0
  fi
  sleep 5
done

echo "ERROR: Backend health check did not report UP at ${HEALTH_URL}" >&2
exit 1
