# VENUE NEXUS

**Multi-tenant, physical-to-digital operations platform.**
Guests scan a QR code at a table or room, verify with an OTP, browse the venue's catalogue, place an order, pay and leave. Staff run the venue from a role-based dashboard.

> **Project status:** This checkout contains a backend persistence foundation through Flyway V019, corresponding entity/repository code, seed utilities, and tests. The feature list and sprint roadmap below describe the intended platform, not a verified end-to-end implementation. The referenced Sprint 1–4 specification documents are not present in this checkout.

---

## Table of contents

- [Overview](#overview)
- [Key features](#key-features)
- [Architecture](#architecture)
- [Tech stack](#tech-stack)
- [Roles and venue hierarchy](#roles-and-venue-hierarchy)
- [Repository structure](#repository-structure)
- [Getting started](#getting-started)
- [Configuration](#configuration)
- [Security principles](#security-principles)
- [Sprint roadmap](#sprint-roadmap)
- [Documentation](#documentation)
- [Branching and contributing](#branching-and-contributing)
- [License](#license)

---

## Overview

VENUE NEXUS lets a business (restaurant first, hotel later) connect its physical spaces to a digital workflow:

1. A business is onboarded as a **tenant** and configures organisations, locations and spaces.
2. Each physical **resource** (for example a table) gets a QR identity.
3. A guest scans the QR code, verifies by OTP and opens a session.
4. The guest browses the catalogue, builds a cart and submits an order.
5. The order is routed to the right department; staff accept, progress and complete it.
6. The guest pays online and receives a receipt. The session then closes.

## Key features

| Area | What it does |
|---|---|
| Tenancy and access | Multi-tenant platform, staff login (JWT), role-based access control, tenant isolation |
| Venue setup | Tenant → organisation → location → building/floor/zone hierarchy, resources, QR generation and revocation |
| Customer portal | QR resolve, OTP verification, session management, catalogue, shared cart, idempotent order submission (installable PWA) |
| Operations | Shared order lifecycle, department routing, staff assignment, venue dashboard, customer-safe status tracking |
| Payments | Gateway integration through a `PaymentProvider` abstraction, signed webhooks, receipts, full and partial refunds |
| Session control | **End Session** button at any time; **automatic logout** when the transaction completes (configurable trigger) |
| AI (optional, separate track) | Menu recommendations, customer chatbot, AI routing *suggestions*. Feature-flagged, off by default, advisory only |
| Audit and security | Hash-chained audit log, append-only audit records, rate limiting, secret scanning |

## Architecture

VENUE NEXUS is a **domain-oriented modular monolith**, not microservices.

```text
React apps (Staff Dashboard, Customer Portal PWA)
        │  REST + OpenAPI
        ▼
Spring Boot Modular Monolith
  ├─ identity / tenancy / venue / resource / QR
  ├─ customer session, catalogue, cart, order
  ├─ operations (routing, lifecycle, assignment)
  ├─ payment (provider abstraction, webhook, refund)
  ├─ ai (optional, flagged, advisory)
  └─ audit / outbox / security
        │
        ├─ PostgreSQL 16 (Flyway migrations)
        ├─ Redis (OTP counters, locks, session status, cart, rate limits)
        └─ MinIO (S3-compatible, development)
```

Core rules:

- The **backend is the authority** for access, pricing, status and payment. The frontend only displays.
- Tenant scope comes from the authenticated token, never from client input.
- Modules talk through public service interfaces and domain events, not each other's repositories.
- Payment status is separate from the operational order status.

## Tech stack

| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 3.x, Maven |
| Security | Spring Security, JWT |
| Data | PostgreSQL 16, Spring Data JPA / Hibernate, HikariCP, Flyway |
| Cache and state | Redis |
| Object storage | MinIO (development) |
| QR | ZXing |
| API docs | springdoc OpenAPI, Swagger UI |
| Frontend | React 18, TypeScript, Vite, React Router, TanStack Query, Tailwind CSS |
| Monorepo | pnpm workspaces |
| Testing | JUnit 5, Mockito, Testcontainers, RestAssured, Vitest, React Testing Library, Playwright |
| Observability | Spring Actuator, Micrometer, structured logging (Logback, MDC trace IDs) |
| Local infra | Docker Compose |
| CI | GitHub Actions |

## Roles and venue hierarchy

**Roles** (final permission matrix is subject to mentor approval):

| Role | Purpose |
|---|---|
| `PLATFORM_ADMIN` | Operates the platform, manages tenant lifecycle |
| `TENANT_ADMIN` | Administers a tenant or organisation |
| `VENUE_MANAGER` | Runs a venue location, resources, QR identities (proposed: refunds) |
| `SUPERVISOR` | Oversees a department or shift |
| `STAFF` | Performs daily venue operations |
| Customer / Guest | Uses the QR-based customer portal |

**Hierarchy:**

```text
Tenant
└── Organisation
    └── Location
        └── Building
            └── Floor
                └── Zone  →  Resource (table, room …)  →  QR identity
```

## Repository structure

```text
venue-nexus/
├── backend/            Spring Boot application (pom.xml, src/)
├── frontend/           React apps and shared packages (pnpm workspace)
├── docs/
│   ├── architecture.md
│   ├── api-contract.md
│   ├── event-contract.md
│   ├── db-schema.md
│   ├── security.md
│   ├── deployment.md
│   └── sprints/        Sprint PRD, TRD, UI/UX and implementation documents
├── docker-compose.yml  PostgreSQL, Redis, MinIO
├── .env.example        Environment template (no real secrets)
└── .github/workflows/  Build, test and secret-scan pipelines
```

## Getting started

### Prerequisites

- Java 21 and Maven
- Node.js (LTS) and pnpm
- Docker and Docker Compose

### Run locally

```bash
# 1. Clone
git clone https://github.com/<your-org>/venue-nexus.git
cd venue-nexus

# 2. Configure environment
cp .env.example .env        # then fill in local values

# 3. Start PostgreSQL, Redis and MinIO
docker compose up -d

# 4. Create the local PostgreSQL database (if not created by Compose)
psql -U postgres -c "CREATE DATABASE venue_nexus;"

# 5. Start the backend (Flyway migrations V1-V4 and V005-V019 run on startup)
cd backend
mvn spring-boot:run

# Optional: start with the local profile to load demo catalogue and Sprint 3 seed data
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

### Database setup, migrations & catalogue seeding

- **Migration directory:** `backend/src/main/resources/db/migration/`
  - Sprint 1: `V1__tenant_and_venue_hierarchy.sql` through `V4__platform_foundation.sql`
  - Sprint 2: `V005__qr_credential.sql` (`qr_credential`), `V006__otp_challenge.sql` (`otp_challenge`), `V007__customer_session.sql` (`customer_session`), `V008__menu_item.sql` (`menu_item`), `V009__server_side_cart.sql` (`server_side_cart`, `cart_item`), `V010__customer_order_and_order_item.sql` (`customer_order`, `order_item`).
  - Sprint 3: `V011__order_workflow_and_tickets.sql` through `V016__stock_level.sql` add order workflow/tickets, payments/webhooks, refunds/receipts, reconciliation/notifications, settings/AI feature flags, and optional stock levels.
  - `V017__location_code.sql` adds the optional `location.location_code` column without imposing a format or uniqueness rule.
  - `V018__sprint3_data_integrity.sql` normalizes legacy `IN_PREPARATION` rows to `PREPARING`, tightens the order-status check, and adds tenant/location-scoped foreign keys and guarded cross-row relationship checks. It is forward-only and does not edit V011–V017.
  - `V019__space_hierarchy_scope.sql` adds tenant/location integrity to nested spaces without editing V018.
- **Before applying V018/V019 to an existing staging database:** configure the normal PostgreSQL connection variables and run `psql -v ON_ERROR_STOP=1 -d $env:PGDATABASE -f .\docs\db-sprint3-integrity-preflight.sql` from PowerShell at the repository root. Review and resolve reported relationship mismatches explicitly; `IN_PREPARATION` rows are normalization candidates. This read-only query does not alter records. Take a normal database backup/snapshot and follow the approved deployment procedure.
- **Schema governance:** Hibernate runs with `ddl-auto: validate`; all schema changes are forward-only Flyway migrations (see [`docs/db-schema.md`](docs/db-schema.md)).
- **Demo catalogue seed data:** Located at `backend/src/main/resources/db/seed/demo-catalogue-seed.json` (24 menu items each for *Café Aroma Hospitality* and *Spice Courtyard Kitchens*) and `backend/src/main/resources/db/seed/demo-catalogue-seed.sql`.
  - Enabled automatically in `local`/`dev` profile when `nexus.seed.demo-catalogue-enabled=true` (`DEMO_CATALOGUE_SEED_ENABLED=true`).
  - Completely idempotent: missing demo tenants/venues/items are inserted once and existing records are never duplicated or overwritten.
  - Manual SQL seeding (optional): `psql -U postgres -d venue_nexus -f backend/src/main/resources/db/seed/demo-catalogue-seed.sql`
- **Sprint 3 operational seed:** `DemoSprint3SeedRunner` runs only under the `local` or `dev` profile when `nexus.seed.demo-sprint3-enabled=true`. The `local` profile defaults `DEMO_SPRINT3_SEED_ENABLED` to `true`; the default application profile uses `false`. It seeds departments, staff-department assignments, location settings and disabled AI flags for both demo tenants. The service is idempotent and preserves existing rows.
- **Run the Sprint 3 seed in PowerShell:** from the repository root, run `$env:DEMO_SPRINT3_SEED_ENABLED = "true"` followed by `mvn -f .\backend\pom.xml spring-boot:run "-Dspring-boot.run.profiles=local"`. Flyway runs on application startup before the profile's seed runner.

This checkout configures Spring Actuator health and metrics endpoints, including HikariCP metrics (`/actuator/health`, `/actuator/metrics`, `/actuator/prometheus`). It does not contain HTTP controllers or a springdoc dependency, so business API routes and Swagger UI are not currently provided.

### Run tests

```bash
cd backend && mvn clean test   # Unit, ArchUnit, Flyway V1-V019, constraint & repository PostgreSQL tests (EmbeddedPostgres)
cd backend && mvn verify       # Full Maven verification build
```

PowerShell equivalent from the repository root:

```powershell
mvn -f .\backend\pom.xml clean test
mvn -f .\backend\pom.xml verify
```

The database integration tests use the project's embedded PostgreSQL setup. To run only the Sprint 3 database tests, use:

```powershell
mvn -f .\backend\pom.xml "-Dtest=FlywayMigrationIntegrationTest,Sprint3EntitiesRepositoriesAndSeedIntegrationTest,Sprint3ConstraintsAndOptimisticLockingIntegrationTest" test
```

## Configuration

All configuration is supplied through environment variables. **Never commit real secrets.**

| Category | Required / Configurable Environment Variables |
|---|---|
| Database | `SPRING_DATASOURCE_URL` (`jdbc:postgresql://localhost:5432/venue_nexus`), `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `HIKARI_MAX_POOL_SIZE`, `HIKARI_MIN_IDLE` |
| Server | `SERVER_PORT` (`8080`) |
| Crypto / Security (Sprint 2) | `OTP_PEPPER`, `MOBILE_HASH_PEPPER`, `MOBILE_ENC_KEY` (32-byte Base64 AES-256-GCM key) |
| Seed Data | `DEMO_CATALOGUE_SEED_ENABLED` (`false` default; `true` in `local` profile) |
| Redis / MinIO | Hosts, credentials (Platform Phase 1) |
| Auth / OTP / Payment / AI | JWT signing secret, SMS provider settings, gateway keys, feature flags |

## Intended security principles

These are platform targets, not verified end-to-end behavior in this checkout. The current backend contains sensitive-data cryptographic utilities and tenant-scoped repository patterns, but no API authentication, authorization, or RBAC layer.

- Backend-enforced RBAC and tenant isolation; cross-tenant access returns not-found.
- QR identifiers are not credentials. A guest must verify by OTP; only hashed tokens are stored.
- Payment card data never reaches VENUE NEXUS (hosted gateway page). Webhooks are signature-verified, replay-protected and checked against the stored amount.
- Amounts always come from the persisted order, never from the client.
- AI never decides access, price, status or payment, and never receives OTPs, contacts, QR tokens, device IDs, JWTs or payment data.
- Hash-chained, append-only audit log. Secrets and personal data are kept out of logs.
- Secret scanning runs in CI.

## Sprint roadmap

| Sprint | Focus | Outcome |
|---|---|---|
| 1 | Foundation | Monorepo, auth and RBAC, tenant and venue hierarchy, resources and QR, audit chain, staff dashboard shell, frozen contracts |
| 2 | Customer flow | QR resolve, OTP, sessions, catalogue, cart, idempotent order submission, **End Session**, automatic-close hook, optional AI recommendations and chatbot |
| 3 | Operations and payment | Order lifecycle, routing, assignment, dashboard, customer tracking, **payment, receipts, refunds**, automatic logout on payment, optional AI routing suggestions |
| 4 | Release readiness | Integration, security verification, deployment, runbooks, handover, payment/session/AI verification |

## Documentation

The README references architecture, API, event, security, deployment, and Sprint 1–4 documents, but they are not present in this checkout. Only the database schema summary is available under `docs/`.

| Document | Purpose | Present in this checkout |
|---|---|
| Architecture | Module boundaries and deployment topology | No |
| API contract | Routes, DTOs, error and response shapes | No |
| Event contract | Domain events and payloads | No |
| Security | Authentication, authorization, threat model | No |
| Deployment | Environments, secrets, operations and runbooks | No |
| Sprint 1–4 PRD/TRD/UI/implementation docs | Acceptance criteria and delivery plans | No |
| Database schema | Relational schema summary | Yes (`docs/db-schema.md`) |

Detailed open-decision tables are not present in this checkout; README references to those decisions remain unresolved here.

## Branching and contributing

- `main`: stable line.
- `develop`: integrated development.
- `feature/<name>`: individual work, merged through pull requests with review.

Before opening a pull request:

1. Keep OpenAPI, event contracts and schema docs in sync with your change.
2. Add or update tests, including negative and cross-tenant cases.
3. Make sure CI (build, tests, architecture checks, secret scan) passes.
4. Never commit secrets, card data or real personal data.

## License

To be decided. Add a `LICENSE` file before making the repository public.

---

**Team Lead:** Rabeesh R
