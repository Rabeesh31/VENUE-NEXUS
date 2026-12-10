# VENUE NEXUS — Sprint 2, Phase 3

Stand-alone Maven service for **Staff identity, MFA, and customer session lifecycle** (Sprint 2, Phase 3).

---

## Project Layout

```text
sprint2/phase3/
├── pom.xml                                  # Java 21, Spring Boot 3.3.4, Maven
├── mvnw / mvnw.cmd / .mvn/wrapper/          # Maven wrapper
├── docker-compose.dev.yml                   # Dev PostgreSQL 16, Redis, Keycloak (pinned versions)
├── .env.example                             # Environment variable template (no real secrets)
├── README.md
├── ASSUMPTIONS.md                           # Working assumptions (to confirm with Rithik)
├── docs/
│   └── session-service-contract.md          # Authoritative contract for teammates
├── infra/keycloak/
│   ├── realm-venue-nexus.json               # Keycloak realm export (roles, mappers, PKCE clients, conditional TOTP, brute-force)
│   └── DEMO_DATA.md                         # Fixed tenant/venue UUIDs & demo users
└── src/
    ├── main/
    │   ├── java/com/venuenexus/
    │   │   ├── VenueNexusPhase3Application.java
    │   │   ├── common/                      # STAND-IN: ApiError, ErrorCode, ApiException, GlobalExceptionHandler, TraceIdFilter
    │   │   ├── port/                        # AuditPort, OutboxPort, ResourcePort, CartPort, SessionBillPort
    │   │   ├── security/                    # SecurityConfig, StaffContextFilter, TenantContext, ScopeContext, StaffAccessPolicy
    │   │   ├── session/
    │   │   │   ├── api/                     # Public contract: SessionService, commands, views, enums
    │   │   │   ├── config/                  # SessionProperties, SessionConfig
    │   │   │   ├── controller/              # CustomerSessionController, StaffSessionController
    │   │   │   ├── domain/                  # CustomerSession, SessionTransitions, EndReasonMapping
    │   │   │   ├── repository/              # Tenant-scoped CustomerSessionRepository
    │   │   │   └── service/                 # SessionServiceImpl, SessionCredentialService, RedisSessionRevocationService, SessionActivityFilter, scheduled jobs
    │   │   └── standalone/                  # STAND-IN: JdbcAuditPort, JdbcOutboxPort, JdbcResourcePort, StandInCartPort, StandInSessionBillPort
    │   └── resources/
    │       ├── application.yml
    │       ├── application-standalone.yml
    │       └── db/standalone/               # STAND-IN Flyway schema (V001, V002; not V005-V010)
    └── test/
        ├── java/com/venuenexus/...
        └── resources/application-test.yml
```

---

## How to Run & Test (Windows, Docker Desktop Required for Containers)

### 1. Run Unit, Security, Filter, Controller & ArchUnit Tests
From `sprint2\phase3`:

```powershell
.\mvnw.cmd clean test
```
*(Or `mvn -o clean test` when dependencies are already cached locally.)*

If Docker Desktop is running, `SessionPostgresIntegrationTest` automatically executes against a `postgres:16.4-alpine` Testcontainer. When Docker is unavailable, those 2 Testcontainers tests are skipped automatically via `@Testcontainers(disabledWithoutDocker = true)`.

### 2. Start Local Dev Infrastructure (`PostgreSQL 16`, `Redis`, `Keycloak`)
```powershell
cd "d:\B.E SEM 2\venue nexus\sprint2\phase3"
copy .env.example .env
# Edit .env and set DB_PASSWORD, REDIS_PASSWORD, KEYCLOAK_ADMIN, KEYCLOAK_ADMIN_PASSWORD,
# DEMO_USER_PASSWORD, and SESSION_CREDENTIAL_SIGNING_KEY (32+ bytes).
docker compose -f docker-compose.dev.yml --env-file .env up -d
```

Set dev passwords on the imported Keycloak users (Keycloak `--import-realm` does not expand `${DEMO_USER_PASSWORD}` inside JSON):
```powershell
docker exec -it venuenexus-p3-keycloak /opt/keycloak/bin/kcadm.sh config credentials `
  --server http://localhost:8080 --realm master --user $env:KEYCLOAK_ADMIN --password $env:KEYCLOAK_ADMIN_PASSWORD

foreach ($u in @("platform.admin@example.test","tenant-a.admin@example.test","tenant-a.manager@example.test","tenant-a.staff@example.test","tenant-b.admin@example.test","tenant-b.manager@example.test","tenant-b.staff@example.test")) {
  docker exec -it venuenexus-p3-keycloak /opt/keycloak/bin/kcadm.sh set-password `
    -r venue-nexus --username $u --new-password $env:DEMO_USER_PASSWORD --temporary
}
```

### 3. Run the Spring Boot Service (`standalone` profile)
```powershell
$env:SPRING_PROFILES_ACTIVE = "standalone"
$env:DB_PASSWORD = "<from .env>"
$env:REDIS_PASSWORD = "<from .env>"
$env:SESSION_CREDENTIAL_SIGNING_KEY = "<32+ byte secret>"
$env:KEYCLOAK_ISSUER_URI = "http://localhost:8081/realms/venue-nexus"
.\mvnw.cmd spring-boot:run
```

---

## Manual Verification for `T-IDP-01` (Keycloak MFA & Brute-Force)

*(In this build environment Docker Desktop was not installed, so live Keycloak realm import and Testcontainers PostgreSQL/Redis execution were not run; `RealmExportTest` verifies the realm JSON rules statically.)*

After starting `docker-compose.dev.yml` and setting temporary passwords:
1. Initiate a PKCE Authorization Code login against `http://localhost:8081/realms/venue-nexus/protocol/openid-connect/auth` using client `staff-web` (`redirect_uri=http://localhost:5173/callback`, `code_challenge_method=S256`).
2. Sign in as `tenant-a.manager@example.test` (`VENUE_MANAGER`): Keycloak requires `CONFIGURE_TOTP` enrolment and a 6-digit authenticator code before issuing an access/refresh token. Confirm the same for `tenant-a.admin@example.test` (`TENANT_ADMIN`) and `platform.admin@example.test` (`PLATFORM_ADMIN`).
3. Sign in as `tenant-a.staff@example.test` (`STAFF`): login completes with password only (no TOTP prompt).
4. Enter an incorrect password 5 times for any demo user: Keycloak temporarily locks out login attempts via `bruteForceProtected`.
5. Decode the issued JWT and verify claims: `tenant_id`, `venue_ids` (array), `roles` (top-level array), and `sub` (absent `tenant_id` for `PLATFORM_ADMIN`).

---

## Stand-Ins to Delete on Merge

All classes and schemas below are labeled `STAND-IN: replaced by team code on merge`:
- `src/main/java/com/venuenexus/common/*` (`ApiError`, `ErrorCode`, `ApiException`, `GlobalExceptionHandler`, `TraceIdFilter`)
- `src/main/java/com/venuenexus/standalone/*` (`JdbcAuditPort`, `JdbcOutboxPort`, `JdbcResourcePort`, `StandInCartPort`, `StandInSessionBillPort`)
- `src/main/resources/db/standalone/*` (`V001__standin_platform_tables.sql`, `V002__standin_customer_session.sql`)
- `src/main/resources/application-standalone.yml`

---

## Project Rules Applied

- **CR-01:** Redis is accessed strictly via Spring Data Redis (`StringRedisTemplate`) without naming any specific Redis client library in config, code comments, or documentation.
- **Tenant isolation & PII:** Raw mobile numbers, credentials, and tokens are never accepted by `SessionService` or written to logs, errors, audit, or outbox payloads.
