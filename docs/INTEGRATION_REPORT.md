# VENUE NEXUS Integration Report

## Scope

The Sprint 1 and Sprint 2 React experiences are integrated into the backend
repository's `frontend/` workspace. Sprint 1 login and dashboard remain the
primary application shell; venue staff can reach guest check-ins, tables/QR,
and menu catalogue from the single **Venue Operations** destination. Scanning
a customer QR opens the integrated customer check-in at `/t/{qrToken}`.
Existing Spring Boot backend modules, migrations, tests, and infrastructure
files were preserved.

## Integration changes

- Replaced the frontend skeleton with the completed hierarchy, resource, QR,
  tenant, organisation, location, and department screens.
- Centralised HTTP calls in `frontend/src/features/shared/apiClient.js`.
- Configured `VITE_API_BASE_URL` with a `http://localhost:8080` default.
- Added bearer access-token handling and one-time refresh-token retry for 401
  responses.
- Added explicit network and API error propagation with trace IDs.
- Sends the backend refresh token during logout so the backend can revoke the
  refresh family and access-token denylist entry.
- Kept Sprint 1 authentication and API data live-only; Sprint 2 mock data is
  opt-in for tests and the customer demo, not used as a fallback for backend
  failures.
- Normalised the backend `UserSummaryDto` (`displayName`/`role`) to the UI's
  `name`/`roles` shape.
- Changed tenant status actions to the backend's `/suspend` and `/reactivate`
  endpoints.
- Set backend CORS defaults for both `http://localhost:5173` and
  `http://127.0.0.1:5173`.
- Fixed Flyway V4's missing SQL type for `audit_log.user_id`.
- Fixed the self-referencing `PUBLIC_BASE_URL` Spring placeholder by using
  the namespaced `venuenexus.qr.public-base-url` property.
- Added an opt-in `local`-profile bootstrap that creates a development tenant
  hierarchy and administrator through the existing password encoder.

## Backend endpoint coverage

| UI capability | Backend route |
|---|---|
| Login | `POST /api/v1/auth/login` |
| Refresh | `POST /api/v1/auth/refresh` |
| Logout | `POST /api/v1/auth/logout` |
| Organisations | `/api/v1/organisations` |
| Locations | `/api/v1/locations` |
| Spaces | `/api/v1/spaces` and `/by-location/{locationId}` |
| Departments | `/api/v1/departments` |
| Resources | `/api/v1/resources` and `/bulk` |
| QR lifecycle | `/api/v1/resources/{id}/qr`, `/reissue`, `/revoke` |
| Tenants | `/api/v1/tenants`, `/suspend`, `/reactivate` |
| Public QR resolution | `POST /api/v1/public/qr/resolve` |
| Customer OTP | `POST /api/v1/customer/otp/request`, `/verify` |
| Staff pending sessions | `GET /api/v1/staff/sessions/pending?venueId=...`, `/{sessionId}/confirm`, `/{sessionId}/reject` |
| Sprint 2 venue resources and QR | `/api/v1/staff/resources`, `/api/v1/staff/resources/{resourceId}/qr*` |
| Sprint 2 catalogue | `/api/v1/staff/menu-items` and per-venue menu item routes |
| Customer session, menu, cart, orders | `/api/v1/customer/session`, `/menu`, `/cart`, `/orders` |

Sprint 2 real API calls share the Sprint 1 authenticated client, including
bearer-token attachment, refresh-on-401, logout, and API error handling.
The customer check-in screen accepts the token from `/t/{qrToken}`, resolves
it, requests OTP, and opens the menu after verification. The local profile
uses a mock SMS sender and exposes a development-only OTP hint; production
SMS delivery was not validated. The optional pre-seeded customer demo remains
available in test/mock mode.
New Sprint 2 QR credentials use `NEXUS_QR_BASE_URL` (default
`http://localhost:5173`) so their `/t/{qrToken}` links open the customer UI.
An already-running backend must be restarted to load this setting.

The embedded staff portal now exposes all three operation screens as tabs
inside the same authenticated workspace: **Guest Check-ins**, **Tables & QR**,
and **Menu Catalogue**. The previously missing pending-session list route was
added and smoke-tested against the live local backend; it returned HTTP 200
with `[]` for the demo venue, which had no pending sessions.

The backend has no `/api/v1/auth/me` or `/api/v1/locations/active` endpoint.
The frontend therefore restores the locally stored authenticated profile and
keeps the selected location as UI state instead of inventing those routes.

## Validation

- Frontend production build: **passed** with `npm run build`.
- Production API behavior: **live-only**; the mock backend is opt-in for tests
  and the customer demo, and is not an automatic fallback for backend errors.
  The frontend does not depend on `/auth/me` or `/locations/active`.
- Backend runtime with Java 21: **passed** using a portable Temurin 21
  runtime. Flyway migrations V1-V4 completed successfully.
- PostgreSQL 16 and Redis 7: **passed** in Docker; both containers reported
  healthy and the backend connected successfully.
- Health and OpenAPI: **passed** (`/actuator/health` and `/v3/api-docs`
  returned HTTP 200).
- CORS preflight: **passed** for the configured frontend origin.
- Real authentication: **passed** for login, bearer authorization, logout,
  and refresh-token invalidation after logout.
- Authenticated API smoke tests: **passed** for organisations, locations,
  spaces, departments, resources, and staff-user listing. Tenant management
  correctly returned HTTP 403 for the `TENANT_ADMIN` account.
- Browser login and dashboard rendering: **passed** against the live backend.
  The visible navigation pages loaded without a frontend runtime error.
- Pending-session list: **passed** against the live backend with a valid
  `venueId`; it returned HTTP 200 and an empty list for the demo venue.
- Customer QR deep link: **passed** in the live frontend at `/t/{qrToken}`;
  it opened Customer QR Check-In and prefilled the token. A valid issued QR
  token was not used for a complete live customer flow.
- Live persisted QR lifecycle: **passed** for resource
  `6a414d5c-9e1e-4f8c-97c2-9ef9453d60c6`; issue returned version 1 with URL,
  SVG, and PNG output, reissue returned version 2, and revoke returned
  `REVOKED`. The public QR resolve controller and customer OTP endpoints are
  present; a complete live QR-to-order scenario was not exercised.
- PostgreSQL audit persistence: **passed** after fixing audit-store bean
  selection. The application previously allowed the in-memory fallback to win
  because conditional bean evaluation occurred before the datasource was
  available. `AuditStoreConfig` now requires the application datasource and
  constructs `JdbcAuditLogStore` directly; in-memory stores remain explicit
  unit-test fixtures. A real login query returned one `AUTH_LOGIN` row with
  actor `465ca0d3-a641-4f44-89f9-a9e38f37e6b7`, tenant
  `85945c07-3e92-4c69-8410-7a529dddb58a`, sequence `1`, 64-character
  `prev_hash`, and 64-character `hash`. A real QR issue then returned one
  `QR_ISSUED` row with the same actor and tenant, sequence `3`, trace
  `audit-qr-issue-20261111`, and exactly one row for that trace. The matching
  `audit_chain` row had `last_sequence=3` and a 64-character `last_hash`.
- Full backend Maven suite: **passed** with 212 tests passing and no errors.
  The earlier `AuditStoreBeanTest` report came from stale compiled test
  classes that were not present in the current source tree; a clean rebuild
  removed that false failure.
- Docker-backed PostgreSQL tests: **passed**. Docker Desktop is connected
  through `DOCKER_HOST=npipe:////./pipe/dockerDesktopLinuxEngine`, and
  Testcontainers 1.21.4 successfully starts PostgreSQL and Ryuk containers.
- Testcontainers rerun evidence: Docker context `desktop-linux`,
  `DOCKER_HOST=npipe:////./pipe/dockerDesktopLinuxEngine`, Testcontainers
  1.21.4, and Java 21 were explicitly used. All 11 PostgreSQL integration
  tests passed with zero skips.
- Targeted `AuditLogServiceTest`: **passed** after the audit-store
  configuration change. The dedicated Testcontainers audit suite also passes.
- Final frontend production build: **passed** with `npm run build`.
- Integrated frontend suite: **passed** with 14 tests across the shell,
  staff screens, QR deep-link entry, and customer flow.
- Complete backend Maven suite: **passed** with 235 tests; 11 were skipped.
- Current local backend health: **passed** (`/actuator/health` returned
  HTTP 200); browser CORS preflight passed for `http://127.0.0.1:5173`.
- Final backend verification: **passed** with `mvnw.cmd test`; 212 tests
  passed, 0 failed, 0 errored, and 0 skipped.
- CI workflow: **defined** in `.github/workflows/ci.yml` for Java 21 backend
  verification, frontend npm build, architecture/documentation checks, and
  high-confidence secret scanning. Remote GitHub Actions execution was not
  available in this local session.
- Postman handoff: **passed for collection delivery and basic live checks**.
  The collection contains 12 authentication/security scenarios. Valid login
  returned 200, bad password returned 401, and unknown email returned 401.
  Fixture-dependent locked-account, refresh-reuse, tenant, location, and
  tampered-token scenarios remain unexecuted rather than being misreported.

## Missing or incomplete backend work

The following items remain incomplete or not verified end-to-end:

1. MinIO is listed as required local infrastructure by TRD section 5.3, but
   it was not started because Docker Hub rejects the pinned
   `minio/minio:RELEASE.2024-05-28T17-19-04Z` manifest and the corresponding
   Quay manifest is unavailable without authentication. The configured image
   source is no longer anonymously pullable; no verified compatible anonymous
   replacement source was found. The backend now contains a MinIO object-store
   adapter and local provider, but neither was exercised against a running
   MinIO service in this integration.
2. Staff Management is available in the frontend for tenant admins and
   venue managers. Real list, create, deactivate, and reactivate operations
   were exercised against `/api/v1/users`.
3. Postman collection handoff is complete; fixture-dependent scenarios remain
   not tested.
4. Public QR resolution, OTP request/verification, order idempotency, session
   activity tracking, and the outbox relay are implemented in source. Their
   full live workflow (including a broker-backed event delivery and QR-to-order
   customer journey) was not verified here.
5. Keycloak MFA and the separate Flutter staff app are not integrated into the
   current React workspace or its live web demo.

No live-demo claim is made for capabilities listed above as unverified.
