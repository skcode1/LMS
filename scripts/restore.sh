#!/usr/bin/env bash
set -euo pipefail
umask 077

MYSQL_CONTAINER="${MYSQL_CONTAINER:-lms_mysql}"
REDIS_CONTAINER="${REDIS_CONTAINER:-lms_redis}"
BACKEND_CONTAINER="${BACKEND_CONTAINER:-lms_backend}"
MANAGEMENT_PORT="${MANAGEMENT_PORT:-9090}"
DB_NAME="${DB_NAME:-logistics}"
DB_USERNAME="${DB_USERNAME:?DB_USERNAME must be set}"
DB_PASSWORD="${DB_PASSWORD:?DB_PASSWORD must be set}"
MYSQL_TLS_ENABLED="${MYSQL_TLS_ENABLED:-true}"
MYSQL_CA_CERT="${MYSQL_CA_CERT:-/etc/mysql/certs/ca.crt}"
HEALTH_URL="${HEALTH_URL:-https://localhost:${MANAGEMENT_PORT}/actuator/health}"
HEALTH_CA_CERT="${HEALTH_CA_CERT:-/etc/certs/ca.crt}"
CUSTOM_HEALTH_URL=false

BACKUP_ENCRYPTION_KEY="${BACKUP_ENCRYPTION_KEY:-}"
BACKUP_ENCRYPTION_KEY_FILE="${BACKUP_ENCRYPTION_KEY_FILE:-}"
BACKUP_PBKDF2_ITERATIONS="${BACKUP_PBKDF2_ITERATIONS:-600000}"

if [[ -z "${BACKUP_ENCRYPTION_KEY}" && -n "${BACKUP_ENCRYPTION_KEY_FILE}" && -f "${BACKUP_ENCRYPTION_KEY_FILE}" ]]; then
  BACKUP_ENCRYPTION_KEY="$(tr -d '\r\n' < "${BACKUP_ENCRYPTION_KEY_FILE}")"
fi

MYSQL_ARCHIVE=""
REDIS_ARCHIVE=""
AUTO_CONFIRM=false

usage() {
  cat <<EOF
Usage: $0 --mysql <mysql_backup.sql.gz.enc> [--redis <redis_dump.rdb.gz.enc>] [--health-url <https-url>] [--yes]

Options:
  --mysql       Path to encrypted or gzipped MySQL dump (.sql.gz.enc or .sql.gz) with matching .sha256 file (required)
  --redis       Optional path to encrypted or gzipped Redis RDB (.rdb.gz.enc or .rdb.gz) with matching .sha256 file
  --health-url  Backend Actuator HTTPS health endpoint to verify after restore (default: ${HEALTH_URL})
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

decrypt_if_needed() {
  local archive="$1"
  local dest="$2"
  if [[ "${archive}" == *.enc ]]; then
    if [[ -z "${BACKUP_ENCRYPTION_KEY}" ]]; then
      echo "ERROR: BACKUP_ENCRYPTION_KEY is required to decrypt ${archive}" >&2
      exit 1
    fi
    openssl enc -d -aes-256-cbc -pbkdf2 -iter "${BACKUP_PBKDF2_ITERATIONS}" \
      -in "${archive}" -out "${dest}" -pass env:BACKUP_ENCRYPTION_KEY
  else
    cp "${archive}" "${dest}"
  fi
  gzip -t "${dest}"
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

TMP_DIR="$(mktemp -d /tmp/lms_restore_XXXXXX)"
trap 'rm -rf "${TMP_DIR}"' EXIT

MYSQL_GZ="${TMP_DIR}/mysql.sql.gz"
decrypt_if_needed "${MYSQL_ARCHIVE}" "${MYSQL_GZ}"

MYSQL_SSL_ARGS=()
if [[ "${MYSQL_TLS_ENABLED}" == "true" ]]; then
  MYSQL_SSL_ARGS=(--ssl-mode=VERIFY_CA "--ssl-ca=${MYSQL_CA_CERT}")
fi

echo "[$(date -u +%FT%TZ)] Restoring MySQL database '${DB_NAME}' into ${MYSQL_CONTAINER}..."
gunzip -c "${MYSQL_GZ}" | docker exec -i -e MYSQL_PWD="${DB_PASSWORD}" "${MYSQL_CONTAINER}" \
  mysql "${MYSQL_SSL_ARGS[@]}" -u"${DB_USERNAME}" "${DB_NAME}"
echo "[$(date -u +%FT%TZ)] MySQL restore complete."

if [[ -n "${REDIS_ARCHIVE}" ]]; then
  echo "[$(date -u +%FT%TZ)] Restoring Redis RDB into ${REDIS_CONTAINER}..."
  REDIS_GZ="${TMP_DIR}/redis.rdb.gz"
  REDIS_RDB="${TMP_DIR}/dump.rdb"
  decrypt_if_needed "${REDIS_ARCHIVE}" "${REDIS_GZ}"
  gunzip -c "${REDIS_GZ}" > "${REDIS_RDB}"
  docker stop "${REDIS_CONTAINER}" >/dev/null
  docker cp "${REDIS_RDB}" "${REDIS_CONTAINER}:/data/dump.rdb"
  docker start "${REDIS_CONTAINER}" >/dev/null
  echo "[$(date -u +%FT%TZ)] Redis restore complete."
fi

echo "[$(date -u +%FT%TZ)] Verifying backend HTTPS health at ${HEALTH_URL}..."
for _attempt in $(seq 1 12); do
  if [[ "${CUSTOM_HEALTH_URL}" == "true" ]]; then
    CURL_ARGS=(-fsS)
    if [[ -n "${HEALTH_CA_CERT}" && -f "${HEALTH_CA_CERT}" ]]; then
      CURL_ARGS+=(--cacert "${HEALTH_CA_CERT}")
    fi
    if curl "${CURL_ARGS[@]}" "${HEALTH_URL}" | grep -q '"status":"UP"'; then
      echo "[$(date -u +%FT%TZ)] Post-restore health verification PASSED."
      exit 0
    fi
  elif docker exec "${BACKEND_CONTAINER}" curl -fsS --cacert "${HEALTH_CA_CERT}" "${HEALTH_URL}" | grep -q '"status":"UP"'; then
    echo "[$(date -u +%FT%TZ)] Post-restore health verification PASSED."
    exit 0
  fi
  sleep 5
done

echo "ERROR: Backend health check did not report UP at ${HEALTH_URL}" >&2
exit 1
