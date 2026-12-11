#!/usr/bin/env bash
set -euo pipefail
umask 077

# Automated backup/offsite/encryption/restore verification drill.
# Modes:
#   --mode local   Verifies AES-256-CBC PBKDF2 encryption, SHA-256 verification, negative tamper
#                  rejection, encrypted-only off-site replication, decryption, and SQLite/SQL restore
#                  verification in an isolated temporary workspace without requiring live containers.
#   --mode docker  Executes a full end-to-end live MySQL/Redis backup & restore drill against
#                  running lms_mysql / lms_redis / lms_backend containers using scripts/backup.sh and
#                  scripts/restore.sh.

MODE="local"
while [[ $# -gt 0 ]]; do
  case "$1" in
    --mode)
      MODE="${2:-local}"
      shift 2
      ;;
    -h|--help)
      echo "Usage: $0 [--mode local|docker]"
      exit 0
      ;;
    *)
      echo "Unknown argument: $1" >&2
      exit 1
      ;;
  esac
done

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

if [[ "${MODE}" == "local" ]]; then
  WORK_DIR="$(mktemp -d /tmp/virex_backup_drill_XXXXXX)"
  trap 'rm -rf "${WORK_DIR}"' EXIT

  PRIMARY_DIR="${WORK_DIR}/primary"
  OFFSITE_DIR="${WORK_DIR}/offsite"
  RESTORE_DIR="${WORK_DIR}/restore"
  mkdir -p "${PRIMARY_DIR}" "${OFFSITE_DIR}" "${RESTORE_DIR}"

  DRILL_KEY="drill-passphrase-$(openssl rand -hex 24)"
  export DRILL_KEY

  # 1. Create deterministic sample SQL + RDB snapshots
  SENTINEL="DRILL-OK-$(date -u +%s)"
  cat > "${WORK_DIR}/mysql_sample.sql" <<EOF
-- Simulated MySQL dump sentinel=${SENTINEL}
CREATE TABLE drill_check (id INT PRIMARY KEY, marker VARCHAR(128));
INSERT INTO drill_check (id, marker) VALUES (1, '${SENTINEL}');
EOF
  printf 'REDIS0011\xfe\x00%s' "${SENTINEL}" > "${WORK_DIR}/redis_sample.rdb"

  gzip -9 -c "${WORK_DIR}/mysql_sample.sql" > "${PRIMARY_DIR}/mysql.sql.gz"
  gzip -9 -c "${WORK_DIR}/redis_sample.rdb" > "${PRIMARY_DIR}/redis.rdb.gz"
  rm -f "${WORK_DIR}/mysql_sample.sql" "${WORK_DIR}/redis_sample.rdb"

  # 2. Encrypt with AES-256-CBC + PBKDF2, delete plaintext, generate SHA-256
  openssl enc -aes-256-cbc -pbkdf2 -iter 600000 -salt \
    -in "${PRIMARY_DIR}/mysql.sql.gz" -out "${PRIMARY_DIR}/mysql.sql.gz.enc" -pass env:DRILL_KEY
  openssl enc -aes-256-cbc -pbkdf2 -iter 600000 -salt \
    -in "${PRIMARY_DIR}/redis.rdb.gz" -out "${PRIMARY_DIR}/redis.rdb.gz.enc" -pass env:DRILL_KEY
  rm -f "${PRIMARY_DIR}/mysql.sql.gz" "${PRIMARY_DIR}/redis.rdb.gz"

  (
    cd "${PRIMARY_DIR}"
    sha256sum mysql.sql.gz.enc > mysql.sql.gz.enc.sha256
    sha256sum redis.rdb.gz.enc > redis.rdb.gz.enc.sha256
  )

  # 3. Copy ONLY encrypted archives + checksums off-site & assert zero plaintext files
  install -m 0600 "${PRIMARY_DIR}/mysql.sql.gz.enc" "${PRIMARY_DIR}/mysql.sql.gz.enc.sha256" \
    "${PRIMARY_DIR}/redis.rdb.gz.enc" "${PRIMARY_DIR}/redis.rdb.gz.enc.sha256" "${OFFSITE_DIR}/"

  if find "${OFFSITE_DIR}" -type f \( -name '*.sql' -o -name '*.sql.gz' -o -name '*.rdb' -o -name '*.rdb.gz' \) | grep -q .; then
    echo "FAIL: Unencrypted archive found in off-site destination!" >&2
    exit 1
  fi

  # 4. Verify encrypted blobs are unreadable without decryption
  if grep -q "${SENTINEL}" "${OFFSITE_DIR}/mysql.sql.gz.enc"; then
    echo "FAIL: Plaintext sentinel leaked into encrypted backup!" >&2
    exit 1
  fi

  # 5. Negative test: wrong passphrase and tampered ciphertext must fail
  if openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 \
      -in "${OFFSITE_DIR}/mysql.sql.gz.enc" -out "${RESTORE_DIR}/bad.gz" -pass pass:wrong-key 2>/dev/null; then
    echo "FAIL: Decryption succeeded with wrong key!" >&2
    exit 1
  fi
  rm -f "${RESTORE_DIR}/bad.gz"

  cp "${OFFSITE_DIR}/mysql.sql.gz.enc" "${RESTORE_DIR}/tampered.enc"
  printf 'X' >> "${RESTORE_DIR}/tampered.enc"
  if (cd "${RESTORE_DIR}" && printf '%s  tampered.enc\n' "$(awk '{print $1}' "${OFFSITE_DIR}/mysql.sql.gz.enc.sha256")" | sha256sum -c - 2>/dev/null); then
    echo "FAIL: Checksum passed on tampered archive!" >&2
    exit 1
  fi
  rm -f "${RESTORE_DIR}/tampered.enc"

  # 6. Verify off-site checksums, decrypt, gunzip, and confirm exact sentinel recovery
  (
    cd "${OFFSITE_DIR}"
    sha256sum -c mysql.sql.gz.enc.sha256
    sha256sum -c redis.rdb.gz.enc.sha256
  )

  openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 \
    -in "${OFFSITE_DIR}/mysql.sql.gz.enc" -out "${RESTORE_DIR}/mysql.sql.gz" -pass env:DRILL_KEY
  openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 \
    -in "${OFFSITE_DIR}/redis.rdb.gz.enc" -out "${RESTORE_DIR}/redis.rdb.gz" -pass env:DRILL_KEY

  gzip -t "${RESTORE_DIR}/mysql.sql.gz" "${RESTORE_DIR}/redis.rdb.gz"
  RESTORED_SQL="$(gunzip -c "${RESTORE_DIR}/mysql.sql.gz")"
  if ! grep -q "VALUES (1, '${SENTINEL}');" <<< "${RESTORED_SQL}"; then
    echo "FAIL: Restored SQL did not contain expected sentinel ${SENTINEL}" >&2
    exit 1
  fi

  echo "BACKUP_RESTORE_DRILL_PASSED mode=local cipher=aes-256-cbc-pbkdf2 sentinel=${SENTINEL}"
  exit 0
fi

if [[ "${MODE}" == "docker" ]]; then
  : "${DB_USERNAME:?DB_USERNAME required}"
  : "${DB_PASSWORD:?DB_PASSWORD required}"
  : "${REDIS_PASSWORD:?REDIS_PASSWORD required}"
  : "${BACKUP_ENCRYPTION_KEY:?BACKUP_ENCRYPTION_KEY required}"

  DRILL_ROOT="$(mktemp -d /tmp/virex_docker_drill_XXXXXX)"
  trap 'rm -rf "${DRILL_ROOT}"' EXIT
  PRIMARY_DIR="${DRILL_ROOT}/primary"
  OFFSITE_DIR="${DRILL_ROOT}/offsite"
  MARKER="DRILL-$(date -u +%Y%m%dT%H%M%SZ)"

  echo "==> Creating drill organization marker in MySQL (${MARKER})"
  docker exec -e MYSQL_PWD="${DB_PASSWORD}" lms_mysql \
    mysql --ssl-mode=VERIFY_CA --ssl-ca=/etc/mysql/certs/ca.crt \
    -u"${DB_USERNAME}" "${DB_NAME:-logistics}" \
    -e "INSERT INTO organizations (code, name, active) VALUES ('${MARKER}', 'Backup Drill Org', TRUE);"

  BACKUP_DIR="${PRIMARY_DIR}" OFFSITE_BACKUP_TARGET="local:${OFFSITE_DIR}" \
    "${SCRIPT_DIR}/backup.sh"

  LATEST_TS="$(ls -1 "${OFFSITE_DIR}" | sort | tail -n 1)"
  MYSQL_BACKUP="$(find "${OFFSITE_DIR}/${LATEST_TS}" -name 'mysql_*.sql.gz.enc' | head -n 1)"
  REDIS_BACKUP="$(find "${OFFSITE_DIR}/${LATEST_TS}" -name 'redis_dump_*.rdb.gz.enc' | head -n 1)"

  echo "==> Removing marker from live MySQL to simulate data loss"
  docker exec -e MYSQL_PWD="${DB_PASSWORD}" lms_mysql \
    mysql --ssl-mode=VERIFY_CA --ssl-ca=/etc/mysql/certs/ca.crt \
    -u"${DB_USERNAME}" "${DB_NAME:-logistics}" \
    -e "DELETE FROM organizations WHERE code = '${MARKER}';"

  echo "==> Restoring from encrypted off-site archive ${MYSQL_BACKUP}"
  "${SCRIPT_DIR}/restore.sh" --mysql "${MYSQL_BACKUP}" --redis "${REDIS_BACKUP}" --yes

  RECOVERED="$(docker exec -e MYSQL_PWD="${DB_PASSWORD}" lms_mysql \
    mysql --ssl-mode=VERIFY_CA --ssl-ca=/etc/mysql/certs/ca.crt \
    -N -s -u"${DB_USERNAME}" "${DB_NAME:-logistics}" \
    -e "SELECT COUNT(*) FROM organizations WHERE code = '${MARKER}';")"
  if [[ "${RECOVERED}" != "1" ]]; then
    echo "FAIL: Marker ${MARKER} was not restored!" >&2
    exit 1
  fi

  docker exec -e MYSQL_PWD="${DB_PASSWORD}" lms_mysql \
    mysql --ssl-mode=VERIFY_CA --ssl-ca=/etc/mysql/certs/ca.crt \
    -u"${DB_USERNAME}" "${DB_NAME:-logistics}" \
    -e "DELETE FROM organizations WHERE code = '${MARKER}';"

  echo "BACKUP_RESTORE_DRILL_PASSED mode=docker restoredMarker=${MARKER}"
  exit 0
fi

echo "ERROR: Unsupported mode '${MODE}' (expected local or docker)" >&2
exit 1
