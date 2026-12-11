#!/usr/bin/env bash
set -euo pipefail
umask 077

BACKUP_DIR="${BACKUP_DIR:-./backups}"
BACKUP_RETENTION_DAYS="${BACKUP_RETENTION_DAYS:-7}"
MYSQL_CONTAINER="${MYSQL_CONTAINER:-lms_mysql}"
REDIS_CONTAINER="${REDIS_CONTAINER:-lms_redis}"
DB_NAME="${DB_NAME:-logistics}"
DB_USERNAME="${DB_USERNAME:?DB_USERNAME must be set}"
DB_PASSWORD="${DB_PASSWORD:?DB_PASSWORD must be set}"
REDIS_PASSWORD="${REDIS_PASSWORD:?REDIS_PASSWORD must be set}"

MYSQL_TLS_ENABLED="${MYSQL_TLS_ENABLED:-true}"
MYSQL_CA_CERT="${MYSQL_CA_CERT:-/etc/mysql/certs/ca.crt}"
REDIS_TLS_ENABLED="${REDIS_TLS_ENABLED:-true}"
REDIS_CA_CERT="${REDIS_CA_CERT:-/etc/redis/certs/ca.crt}"

BACKUP_ENCRYPTION_KEY="${BACKUP_ENCRYPTION_KEY:-}"
BACKUP_ENCRYPTION_KEY_FILE="${BACKUP_ENCRYPTION_KEY_FILE:-}"
BACKUP_PBKDF2_ITERATIONS="${BACKUP_PBKDF2_ITERATIONS:-600000}"
OFFSITE_BACKUP_TARGET="${OFFSITE_BACKUP_TARGET:-}"
ALLOW_UNENCRYPTED_BACKUP="${ALLOW_UNENCRYPTED_BACKUP:-false}"

if [[ -z "${BACKUP_ENCRYPTION_KEY}" && -n "${BACKUP_ENCRYPTION_KEY_FILE}" && -f "${BACKUP_ENCRYPTION_KEY_FILE}" ]]; then
  BACKUP_ENCRYPTION_KEY="$(tr -d '\r\n' < "${BACKUP_ENCRYPTION_KEY_FILE}")"
fi

if [[ -z "${BACKUP_ENCRYPTION_KEY}" && "${ALLOW_UNENCRYPTED_BACKUP}" != "true" ]]; then
  echo "ERROR: BACKUP_ENCRYPTION_KEY (or BACKUP_ENCRYPTION_KEY_FILE) is required for AES-256 encrypted backups" >&2
  exit 1
fi

if ! command -v openssl >/dev/null 2>&1; then
  echo "ERROR: openssl is required to encrypt backup archives" >&2
  exit 1
fi

TIMESTAMP="$(date -u +%Y%m%dT%H%M%SZ)"
TARGET_DIR="${BACKUP_DIR}/${TIMESTAMP}"
MYSQL_PLAIN="${TARGET_DIR}/mysql_${DB_NAME}_${TIMESTAMP}.sql.gz"
MYSQL_ENC="${MYSQL_PLAIN}.enc"
REDIS_PLAIN="${TARGET_DIR}/redis_dump_${TIMESTAMP}.rdb.gz"
REDIS_ENC="${REDIS_PLAIN}.enc"
REDIS_TMP_RDB="${TARGET_DIR}/dump.rdb"
MANIFEST_FILE="${TARGET_DIR}/manifest.json"

mkdir -p "${TARGET_DIR}"

cleanup_plaintext() {
  rm -f "${MYSQL_PLAIN}" "${REDIS_PLAIN}" "${REDIS_TMP_RDB}"
}
trap cleanup_plaintext EXIT

encrypt_and_checksum() {
  local plain_file="$1"
  local enc_file="$2"

  openssl enc -aes-256-cbc -pbkdf2 -iter "${BACKUP_PBKDF2_ITERATIONS}" -salt \
    -in "${plain_file}" -out "${enc_file}" -pass env:BACKUP_ENCRYPTION_KEY
  rm -f "${plain_file}"

  (
    cd "$(dirname "${enc_file}")"
    sha256sum "$(basename "${enc_file}")" > "$(basename "${enc_file}").sha256"
  )
}

echo "[$(date -u +%FT%TZ)] Starting encrypted backup into ${TARGET_DIR}"

MYSQL_SSL_ARGS=()
if [[ "${MYSQL_TLS_ENABLED}" == "true" ]]; then
  MYSQL_SSL_ARGS=(--ssl-mode=VERIFY_CA "--ssl-ca=${MYSQL_CA_CERT}")
fi

docker exec -e MYSQL_PWD="${DB_PASSWORD}" "${MYSQL_CONTAINER}" \
  mysqldump \
  "${MYSQL_SSL_ARGS[@]}" \
  --single-transaction \
  --routines \
  --triggers \
  --no-tablespaces \
  -u"${DB_USERNAME}" \
  "${DB_NAME}" | gzip -9 > "${MYSQL_PLAIN}"

encrypt_and_checksum "${MYSQL_PLAIN}" "${MYSQL_ENC}"
echo "[$(date -u +%FT%TZ)] MySQL encrypted backup complete: ${MYSQL_ENC}"

REDIS_CLI_ARGS=(-a "${REDIS_PASSWORD}" --no-auth-warning)
if [[ "${REDIS_TLS_ENABLED}" == "true" ]]; then
  REDIS_CLI_ARGS+=(--tls --cacert "${REDIS_CA_CERT}")
fi

BEFORE_SAVE="$(docker exec "${REDIS_CONTAINER}" redis-cli "${REDIS_CLI_ARGS[@]}" LASTSAVE | tr -d '\r')"
docker exec "${REDIS_CONTAINER}" redis-cli "${REDIS_CLI_ARGS[@]}" BGSAVE >/dev/null

WAIT_SECONDS=0
MAX_WAIT_SECONDS=60
while true; do
  AFTER_SAVE="$(docker exec "${REDIS_CONTAINER}" redis-cli "${REDIS_CLI_ARGS[@]}" LASTSAVE | tr -d '\r')"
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
gzip -9 -c "${REDIS_TMP_RDB}" > "${REDIS_PLAIN}"
rm -f "${REDIS_TMP_RDB}"

encrypt_and_checksum "${REDIS_PLAIN}" "${REDIS_ENC}"
echo "[$(date -u +%FT%TZ)] Redis encrypted backup complete: ${REDIS_ENC}"

MYSQL_SHA="$(awk '{print $1}' "${MYSQL_ENC}.sha256")"
REDIS_SHA="$(awk '{print $1}' "${REDIS_ENC}.sha256")"

cat > "${MANIFEST_FILE}" <<EOF
{
  "timestamp": "${TIMESTAMP}",
  "cipher": "aes-256-cbc-pbkdf2",
  "pbkdf2Iterations": ${BACKUP_PBKDF2_ITERATIONS},
  "mysqlArchive": "$(basename "${MYSQL_ENC}")",
  "mysqlSha256": "${MYSQL_SHA}",
  "redisArchive": "$(basename "${REDIS_ENC}")",
  "redisSha256": "${REDIS_SHA}",
  "tlsMysql": ${MYSQL_TLS_ENABLED},
  "tlsRedis": ${REDIS_TLS_ENABLED}
}
EOF

if [[ -n "${OFFSITE_BACKUP_TARGET}" ]]; then
  echo "[$(date -u +%FT%TZ)] Replicating encrypted artifacts off-site -> ${OFFSITE_BACKUP_TARGET}"
  if [[ "${OFFSITE_BACKUP_TARGET}" == s3://* ]]; then
    TARGET_URI="${OFFSITE_BACKUP_TARGET%/}/${TIMESTAMP}/"
    aws s3 cp "${MYSQL_ENC}" "${TARGET_URI}" --sse AES256
    aws s3 cp "${MYSQL_ENC}.sha256" "${TARGET_URI}" --sse AES256
    aws s3 cp "${REDIS_ENC}" "${TARGET_URI}" --sse AES256
    aws s3 cp "${REDIS_ENC}.sha256" "${TARGET_URI}" --sse AES256
    aws s3 cp "${MANIFEST_FILE}" "${TARGET_URI}" --sse AES256
  else
    LOCAL_OFFSITE="${OFFSITE_BACKUP_TARGET#local:}/${TIMESTAMP}"
    mkdir -p "${LOCAL_OFFSITE}"
    install -m 0600 "${MYSQL_ENC}" "${MYSQL_ENC}.sha256" "${REDIS_ENC}" "${REDIS_ENC}.sha256" "${MANIFEST_FILE}" "${LOCAL_OFFSITE}/"
    (
      cd "${LOCAL_OFFSITE}"
      sha256sum -c "$(basename "${MYSQL_ENC}").sha256"
      sha256sum -c "$(basename "${REDIS_ENC}").sha256"
    )
  fi
  echo "[$(date -u +%FT%TZ)] Off-site encrypted copy verified."
fi

# Prune backups older than retention window
find "${BACKUP_DIR}" -mindepth 1 -maxdepth 2 -type f -mtime +"${BACKUP_RETENTION_DAYS}" -delete
find "${BACKUP_DIR}" -mindepth 1 -maxdepth 1 -type d -empty -delete

echo "[$(date -u +%FT%TZ)] Backup finished successfully (retention=${BACKUP_RETENTION_DAYS}d)"
