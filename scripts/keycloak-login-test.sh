#!/usr/bin/env bash
set -euo pipefail

# Sprint 4 Phase 3 - Step 3.1: Keycloak 25.0 Realm Import & Policy Smoke Check
# Requires Docker. Do NOT enable password grant on the real realm.

REALM_FILE="$(cd "$(dirname "$0")/.." && pwd)/infra/keycloak/realm-venue-nexus.json"
KC_PORT="${KC_PORT:-8180}"
KC_CONTAINER="vn-kc-phase3-test"

cleanup() {
  docker rm -f "$KC_CONTAINER" >/dev/null 2>&1 || true
}
trap cleanup EXIT

echo "1. Validating realm JSON settings..."
jq -e '.accessTokenLifespan == 900' "$REALM_FILE" >/dev/null
jq -e '.ssoSessionIdleTimeout == 1800' "$REALM_FILE" >/dev/null
jq -e '.ssoSessionMaxLifespan == 28800' "$REALM_FILE" >/dev/null
jq -e '.revokeRefreshToken == true' "$REALM_FILE" >/dev/null
jq -e '.bruteForceProtected == true' "$REALM_FILE" >/dev/null
jq -e '.clients[] | select(.clientId=="staff-web" and .publicClient==true and .attributes."pkce.code.challenge.method"=="S256" and (.directAccessGrantsEnabled==false))' "$REALM_FILE" >/dev/null
jq -e '.clients[] | select(.clientId=="staff-mobile" and .publicClient==true and .attributes."pkce.code.challenge.method"=="S256" and (.directAccessGrantsEnabled==false))' "$REALM_FILE" >/dev/null
jq -e '.clients[] | select(.clientId=="venue-nexus-api" and .bearerOnly==true)' "$REALM_FILE" >/dev/null
echo "   OK: realm JSON checks passed."

echo "2. Starting Keycloak 25.0 with --import-realm..."
docker run -d --name "$KC_CONTAINER" \
  -p "${KC_PORT}:8080" \
  -e KEYCLOAK_ADMIN=admin \
  -e KEYCLOAK_ADMIN_PASSWORD=change-me-local-only \
  -v "${REALM_FILE}:/opt/keycloak/data/import/realm-venue-nexus.json:ro" \
  quay.io/keycloak/keycloak:25.0 start-dev --import-realm >/dev/null

echo "3. Waiting for OIDC discovery endpoint..."
for i in $(seq 1 40); do
  if curl -fsS "http://localhost:${KC_PORT}/realms/venue-nexus/.well-known/openid-configuration" >/dev/null 2>&1; then
    echo "   OK: Keycloak realm imported and discovery endpoint live."
    break
  fi
  sleep 2
done

curl -fsS "http://localhost:${KC_PORT}/realms/venue-nexus/.well-known/openid-configuration" | jq '{issuer, jwks_uri, code_challenge_methods_supported}'
echo "DONE: Run browser PKCE flow against /protocol/openid-connect/auth for T-KC-01 TOTP verification."
