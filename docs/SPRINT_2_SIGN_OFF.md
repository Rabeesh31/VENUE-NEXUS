# Sprint 2 Release Sign-Off

**Date:** 2026-12-22  
**Status:** Ready for Release (Demo / Staging)

## SMS Provider Decision
- **Approved for Sprint 2 Release:** `NEXUS_SMS_PROVIDER=mock` (`MockSmsSender`).
- Real SMS credentials (`NEXUS_SMS_API_URL`, `SMS_API_KEY`, `NEXUS_SMS_SENDER_ID`, `NEXUS_SMS_DLT_TEMPLATE_ID`) are deferred until production go-live. To switch later, set `NEXUS_SMS_PROVIDER=provider` along with those four environment variables in `.env`.

## Verified Live Checks
- **Kong (`:8000`):** `PASS` — `HTTP 429` hit on request #31 for `POST /api/v1/public/qr/resolve` (`infra/kong/kong.yml`).
- **Keycloak (`:8081`):** `PASS` — `/realms/venue-nexus/.well-known/openid-configuration` reachable (`infra/keycloak/realm-venue-nexus.json`).
- **Redpanda (`:19092` / `:9644`):** `PASS` — `/v1/status/ready` returned `200`.
- **Prometheus (`:9090`):** `PASS` — `/-/ready` returned `200`.
- **Grafana (`:3001`):** `PASS` — `/api/health` returned `200`.
- **Loki (`:3100`):** `PASS` — `/ready` returned `200`.
- **PostgreSQL (`:5432`) & Redis (`:6379`):** Healthy.
- **Spring Boot Backend (`:8080`):** `/actuator/health` = `UP`; full smoke test passed (login, invalid QR `404`, QR sheets PNG/PDF `200`, QR reissue → resolve → OTP → staff confirm → menu → cart → idempotent order `PLACED` → manual End Session `ENDED_MANUAL` → closed-session order rejection `401`).
- **React Frontend (`:5173`):** `HTTP 200`.
