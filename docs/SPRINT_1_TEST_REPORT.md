# VENUE NEXUS Sprint 1 Test Report

## Execution summary

| Category | Result |
|---|---:|
| Backend tests executed | 212 |
| Backend failures | 0 |
| Backend errors | 0 |
| Backend skipped | 0 |
| Frontend production build | PASS |
| Backend Maven test suite | PASS — 212 passed, 0 failed, 0 errors, 0 skipped |
| Docker CLI disposable-container test | PASS |
| PostgreSQL Compose service | PASS |
| Redis Compose service | PASS |
| Testcontainers PostgreSQL/audit tests | PASS — 11 passed, 0 skipped |
| MinIO pull and health | BLOCKED |
| Running-application PostgreSQL audit persistence | PASS |
| Postman authentication handoff checks | PASS — 3 live scenarios |

## Evidence

### Passed

- `backend/mvnw.cmd -f backend/pom.xml test` with Docker Desktop:
  212 tests, 0 failures, 0 errors, 0 skipped.
- `frontend/npm run build`: Vite build completed successfully.
- PostgreSQL 16.3 and Redis 7.2.5 Compose containers reported healthy.
- Docker `hello-world` ran successfully through the Docker Desktop daemon.
- Flyway migrations V1–V5 completed in the PostgreSQL integration test environment.
- `/actuator/health` and `/v3/api-docs` returned HTTP 200.
- CORS preflight for the Vite origin succeeded.
- Real login issued JWT and refresh tokens.
- Logout revoked the refresh path; refresh after logout was rejected.
- Browser dashboard navigation and Staff Management create/deactivate/reactivate
  operations used the live backend.
- Tenant-admin access to platform-only tenant management returned HTTP 403.
- Live persisted QR lifecycle completed for resource
  `6a414d5c-9e1e-4f8c-97c2-9ef9453d60c6`: issue (version 1) returned URL/SVG/PNG,
  reissue returned version 2, and revoke returned `REVOKED`.
- Direct PostgreSQL audit verification passed after the JDBC-store fix:
  login created one `AUTH_LOGIN` row, and QR issue created one `QR_ISSUED`
  row with the expected actor, tenant, sequence, trace ID, details, 64-byte
  hash fields, and matching `audit_chain.last_sequence`. The QR trace query
  returned exactly one row.
- Postman collection handoff contains 12 authentication/security requests.
  The live environment was corrected to use `admin@localhost`; valid login
  returned 200, bad password returned 401, and unknown email returned 401.
  Remaining requests require seeded fixture accounts or test-only endpoints
  and remain NOT TESTED.
- The backend does not expose a public QR resolution endpoint; the service-level
  validator is explicitly reserved for Sprint 2, so public invalid-token
  rejection was not testable through HTTP.

### Outstanding (not test failures)

- Docker Desktop must be running for the PostgreSQL Testcontainers tests.
  Verified with Docker Desktop 29.8.0, Testcontainers 1.21.4, Java 21, and
  `DOCKER_HOST=npipe:////./pipe/dockerDesktopLinuxEngine`.
- `PostgresAuditLogStoreTest`: all 7 PostgreSQL tests passed.
- `ResourcePostgresIntegrationTest`: all 4 PostgreSQL tests passed.
- MinIO cannot be pulled from the configured `minio/minio` tag, and the
  corresponding public Quay source requires authentication.
- No object-storage client or CRUD operation is implemented in the current
  backend, so object-storage behavior is not testable.
- `.github/workflows/ci.yml` is present and now defines Java 21 backend
  verification, frontend npm build, architecture/documentation checks, and a
  high-confidence secret scan. Remote GitHub Actions execution was not
  available from this local session.

## Required follow-up

1. Keep public invalid-token resolution marked deferred until the Sprint 2
   endpoint is approved and implemented.
2. Decide whether MinIO is mandatory for Sprint 1 infrastructure. If it is,
   provide an approved authenticated/private registry source or a verified
   compatible image.
3. Add or restore the approved GitHub Actions workflows if CI is a mandatory
   release gate.
