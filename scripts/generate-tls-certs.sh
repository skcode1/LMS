#!/usr/bin/env bash
set -euo pipefail

# Generates an internal Root CA and signed TLS certificates/keystores for every
# service in the VIREX LOGI production Docker stack (ingress, backend, MySQL, Redis,
# Prometheus, Loki, Tempo, Grafana).

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
CERT_DIR="${CERT_DIR:-${REPO_ROOT}/infra/certs}"
KEYSTORE_PASSWORD="${TLS_KEYSTORE_PASSWORD:-change-keystore-pass}"
DAYS="${TLS_CERT_DAYS:-365}"

mkdir -p "${CERT_DIR}"
umask 077

if ! command -v openssl >/dev/null 2>&1; then
  echo "ERROR: openssl is required to generate TLS certificates" >&2
  exit 1
fi

echo "==> Generating Root CA in ${CERT_DIR}"
openssl genrsa -out "${CERT_DIR}/ca.key" 4096 2>/dev/null
openssl req -x509 -new -nodes -key "${CERT_DIR}/ca.key" -sha256 -days 1825 \
  -subj "/C=US/O=VIREX LOGI/CN=VIREX-Internal-Root-CA" \
  -out "${CERT_DIR}/ca.crt"

generate_service_cert() {
  local name="$1"
  local san="$2"

  echo "==> Signing TLS certificate for ${name} (${san})"
  openssl genrsa -out "${CERT_DIR}/${name}.key" 2048 2>/dev/null

  cat > "${CERT_DIR}/${name}.ext" <<EOF
basicConstraints=CA:FALSE
keyUsage = digitalSignature, keyEncipherment
extendedKeyUsage = serverAuth, clientAuth
subjectAltName = ${san}
EOF

  openssl req -new -key "${CERT_DIR}/${name}.key" \
    -subj "/C=US/O=VIREX LOGI/CN=${name}" \
    -out "${CERT_DIR}/${name}.csr"

  openssl x509 -req -in "${CERT_DIR}/${name}.csr" \
    -CA "${CERT_DIR}/ca.crt" -CAkey "${CERT_DIR}/ca.key" -CAcreateserial \
    -out "${CERT_DIR}/${name}.crt" -days "${DAYS}" -sha256 \
    -extfile "${CERT_DIR}/${name}.ext" 2>/dev/null

  rm -f "${CERT_DIR}/${name}.csr" "${CERT_DIR}/${name}.ext"
}

generate_service_cert "ingress" "DNS:localhost,DNS:frontend,DNS:virex.local,IP:127.0.0.1"
generate_service_cert "backend" "DNS:backend,DNS:localhost,IP:127.0.0.1"
generate_service_cert "mysql" "DNS:mysql,DNS:localhost,IP:127.0.0.1"
generate_service_cert "redis" "DNS:redis,DNS:localhost,IP:127.0.0.1"
generate_service_cert "prometheus" "DNS:prometheus,DNS:localhost,IP:127.0.0.1"
generate_service_cert "loki" "DNS:loki,DNS:localhost,IP:127.0.0.1"
generate_service_cert "tempo" "DNS:tempo,DNS:localhost,IP:127.0.0.1"
generate_service_cert "grafana" "DNS:grafana,DNS:localhost,IP:127.0.0.1"

echo "==> Exporting Java PKCS12 keystore & truststore"
openssl pkcs12 -export \
  -in "${CERT_DIR}/backend.crt" \
  -inkey "${CERT_DIR}/backend.key" \
  -certfile "${CERT_DIR}/ca.crt" \
  -name backend \
  -out "${CERT_DIR}/backend-keystore.p12" \
  -passout "pass:${KEYSTORE_PASSWORD}"

rm -f "${CERT_DIR}/truststore.p12"
if command -v keytool >/dev/null 2>&1; then
  keytool -importcert -noprompt -alias virex-internal-ca \
    -file "${CERT_DIR}/ca.crt" \
    -keystore "${CERT_DIR}/truststore.p12" \
    -storetype PKCS12 \
    -storepass "${KEYSTORE_PASSWORD}" >/dev/null
else
  echo "WARN: keytool not found; truststore.p12 not created (install JDK to generate truststore.p12)" >&2
fi

# Container non-root UIDs need read permission on public certs; keys stay strict where possible
chmod 0644 "${CERT_DIR}"/*.crt "${CERT_DIR}/truststore.p12" 2>/dev/null || true
chmod 0640 "${CERT_DIR}"/*.key "${CERT_DIR}/backend-keystore.p12" 2>/dev/null || true
rm -f "${CERT_DIR}/ca.srl"

echo "==> TLS certificate generation complete in ${CERT_DIR}"
