# VENUE NEXUS — Database Schema & Relational Contracts (Sprint 1–3)

Document Version: 3.0  
Date: 16 December 2026  
Status: Current repository schema summary (Migrations V1–V4 and V005–V019)  
Target Database: PostgreSQL 16  
Migration Tool: Flyway  

The migration SQL is authoritative. This document summarizes the schema currently
defined by migrations V1–V019; it does not imply that application workflows or APIs
for every table are implemented.

---

## 1. Architecture & Multi-Tenancy Principles

1. **Shared Database, Shared Schema Multi-Tenancy**:
   - Tenant-owned business tables generally include `tenant_id`; `app_user` allows `NULL` only for `PLATFORM_ADMIN`. Global or dependent tables such as `refresh_token`, `resource_qr`, `webhook_event`, and `idempotency_record` do not carry their own `tenant_id`. `audit_log` and `outbox_event` have nullable tenant scope.
   - Foreign keys enforce referenced-row existence and configured delete behavior. Most are single-column references; they do not by themselves enforce that a parent row's tenant matches the child's `tenant_id`.
2. **Tenant Scoping at Repository Layer**:
   - `TenantScopedRepository<T, ID>` omits unscoped `findById` and `findAll` and requires `tenantId` for its built-in reads. Business repository methods must also include tenant criteria where applicable.
   - Repository query scoping is not authentication or authorization: callers must obtain tenant scope from a trusted server-side identity/context. The current checkout does not contain the API/security layer that would enforce that boundary end to end.
3. **Primary Keys & Timestamps**:
   - Primary keys use UUIDs (`gen_random_uuid()`).
   - All timestamps use `TIMESTAMPTZ` stored strictly in UTC (`spring.jpa.properties.hibernate.jdbc.time_zone: UTC`).
4. **Monetary Representation**:
   - Monetary values in PostgreSQL are stored as exact integer minor units (`BIGINT` paise, e.g., `48000` = ₹480.00) with `CHECK (... >= 0)`.
   - Java domain helpers expose exact `BigDecimal` values via `MoneyUtils` without floating-point arithmetic.
5. **Security & Data Confidentiality**:
   - Passwords, refresh tokens, QR tokens, OTPs, and mobile lookup keys are stored strictly as cryptographic hashes (`BCrypt`, `SHA-256`, or keyed `HMAC-SHA256`).
   - Customer mobile numbers are stored separately as `mobile_hash` (HMAC-SHA256 for index lookup) and `mobile_enc` (`BYTEA` AES-256-GCM ciphertext). Plaintext OTPs and plaintext mobile numbers are never persisted or logged.
6. **Schema Governance**:
   - `spring.jpa.hibernate.ddl-auto: validate` is enforced. All schema changes must be forward-only Flyway migrations.

---

## 2. Relational Hierarchy Overview

```text
Tenant (V1)
 └── Organisation (V1)
      └── Location / Venue (V1)
           ├── Space (Building -> Floor -> Zone) (V1)
           ├── Department (Kitchen, Bar, Bakery, Grill, Desserts) (V1)
           ├── Resource (Table, Room) (V3)
           │    ├── ResourceQr (Sprint 1 V3)
           │    ├── QrCredential (Sprint 2 V005 - 1 active per resource)
           │    ├── OtpChallenge (Sprint 2 V006)
           │    └── CustomerSession (Sprint 2 V007 - 1 active per mobile per venue)
           │         ├── ServerSideCart -> CartItem (Sprint 2 V009)
           │         └── CustomerOrder -> OrderItem (Sprint 2 V010 - immutable snapshots)
           ├── MenuItem (Sprint 2 V008)
           ├── Order workflow, department tickets, and staff assignments (Sprint 3 V011)
           ├── Payments and webhook idempotency (Sprint 3 V012)
           ├── Refunds and receipts (Sprint 3 V013)
           ├── Reconciliation and notifications (Sprint 3 V014)
           ├── Location settings, feature flags, and AI suggestions (Sprint 3 V015)
           └── Optional stock levels (Sprint 3 V016)
```

> **Sprint 1 Venue Mapping Note:** Sprint 1 V1 defines the physical venue table as `location`. Sprint 2 tables (`otp_challenge`, `customer_session`, `menu_item`, `server_side_cart`, `customer_order`) use the TRD column name `venue_id` with an explicit foreign key `REFERENCES location(id)` to reuse the existing Sprint 1 hierarchy without duplication.

---

## 3. Sprint 1 Baseline Migrations (V1 – V4) — Preserved Unchanged

### Flyway V1: Tenant and Venue Hierarchy (`V1__tenant_and_venue_hierarchy.sql`)
- **`tenant`**: `id` (UUID PK), `name`, `status` (`ACTIVE`/`SUSPENDED`), `branding` (JSONB), `created_at`, `updated_at`. Index: `idx_tenant_status`.
- **`organisation`**: `id`, `tenant_id` (FK -> `tenant`), `name`, `status`, timestamps. `UNIQUE (tenant_id, name)`.
- **`location`**: `id`, `tenant_id` (FK -> `tenant`), `organisation_id` (FK -> `organisation`), `name`, `timezone`, `currency`, `config` (JSONB), timestamps. `UNIQUE (tenant_id, organisation_id, name)`. Nullable `location_code` is added later by V017.
- **`space`**: `id`, `tenant_id`, `location_id`, `parent_space_id` (self-FK), `space_type` (`BUILDING`, `FLOOR`, `ZONE`), `name`, timestamps. `UNIQUE (location_id, parent_space_id, name)`.
- **`department`**: `id`, `tenant_id`, `location_id`, `name`, `department_type`, timestamps. `UNIQUE (tenant_id, location_id, name)`.

### Flyway V2: Staff Identity (`V2__staff_identity.sql`)
- **`app_user`**: `id`, `tenant_id` (nullable only for `PLATFORM_ADMIN`), `organisation_id`, `location_id`, `department_id`, `email`, `password_hash`, `display_name`, `role`, `status`, `is_available`, `failed_login_count`, `locked_until`, `last_login_at`, timestamps. Unique lower-case index `uq_app_user_email_lower`.
- **`refresh_token`**: `id`, `user_id` (FK -> `app_user`), `token_hash` (UNIQUE), `token_family`, `expires_at`, `revoked_at`, `replaced_by_token_id`, `created_at`.

### Flyway V3: Resource and QR Identity (`V3__resource_and_qr.sql`)
- **`resource`**: `id`, `tenant_id`, `location_id`, `space_id`, `department_id`, `resource_code`, `display_name`, `resource_type`, `status`, `activation_policy`, `capabilities` (JSONB), timestamps. `UNIQUE (tenant_id, location_id, resource_code)`.
- **`resource_qr`**: `id`, `resource_id`, `token_hash` (UNIQUE), `version`, `status`, `issued_by_user_id`, `revoked_at`, `revocation_reason`, `created_at`. Partial unique index `uq_resource_single_active_qr ON resource_qr(resource_id) WHERE status = 'ACTIVE'`.

### Flyway V4: Platform Foundations (`V4__platform_foundation.sql`)
- **`audit_log`**: Hash-chained append-only audit log (`tenant_id`, `user_id`, `tenant_sequence`, `event_type`, `outcome`, `trace_id`, `ip_address_hash`, `event_detail`, `previous_row_hash`, `current_row_hash`, `created_at`). `UNIQUE (tenant_id, tenant_sequence)`.
- **`idempotency_record`**: `id`, `idempotency_key`, `scope`, `actor_id`, `request_hash`, `status`, `response_code`, `response_body`, `expires_at`, timestamps. `UNIQUE (idempotency_key, scope)`.
- **`outbox_event`**: `id`, `tenant_id`, `location_id`, `event_type`, `aggregate_type`, `aggregate_id`, `payload` (JSONB), `status`, `attempts`, `last_attempt_at`, `published_at`, `created_at`.

---

## 4. Sprint 2 Migrations (V005 – V010)

### Flyway V005: QR Credential (`V005__qr_credential.sql`)

#### 13. `qr_credential`
Stores issued, revoked, and reissued Sprint 2 customer-facing QR credentials.
- `id` `UUID PRIMARY KEY DEFAULT gen_random_uuid()`
- `tenant_id` `UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE`
- `resource_id` `UUID NOT NULL REFERENCES resource(id) ON DELETE CASCADE`
- `token_hash` `VARCHAR(64) NOT NULL` — SHA-256 hex digest of 32-byte Base64URL token
- `version` `INT NOT NULL DEFAULT 1 CHECK (version > 0)`
- `status` `VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'REVOKED'))`
- `issued_by_user_id` `UUID REFERENCES app_user(id) ON DELETE SET NULL`
- `issued_at` `TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
- `revoked_at` `TIMESTAMPTZ`
- `revocation_reason` `VARCHAR(255)`
- `replaced_by_credential_id` `UUID REFERENCES qr_credential(id) ON DELETE SET NULL`
- `created_at`, `updated_at` `TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
- **Constraints**:
  - `uq_qr_credential_token_hash`: `UNIQUE (token_hash)`
  - `chk_qr_credential_revoked_timestamp`: `(status = 'ACTIVE' AND revoked_at IS NULL) OR (status = 'REVOKED' AND revoked_at IS NOT NULL)`
- **Indexes**:
  - `idx_qr_resource` ON `(tenant_id, resource_id)`
  - `uq_qr_credential_single_active_resource`: `CREATE UNIQUE INDEX ... ON qr_credential (resource_id) WHERE status = 'ACTIVE'`

---

### Flyway V006: OTP Challenge (`V006__otp_challenge.sql`)

#### 14. `otp_challenge`
Stores SMS OTP verification state without any plaintext OTP or plaintext mobile number.
- `id` `UUID PRIMARY KEY DEFAULT gen_random_uuid()`
- `tenant_id` `UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE`
- `venue_id` `UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE`
- `resource_id` `UUID NOT NULL REFERENCES resource(id) ON DELETE CASCADE`
- `mobile_hash` `VARCHAR(64) NOT NULL` — HMAC-SHA256 hex of E.164 mobile
- `mobile_enc` `BYTEA NOT NULL` — AES-256-GCM encrypted E.164 mobile (`IV || ciphertext`)
- `otp_hash` `VARCHAR(64) NOT NULL` — HMAC-SHA256(otp, pepper + ":" + salt)
- `salt` `VARCHAR(32) NOT NULL` — 16-byte random hex salt
- `channel` `VARCHAR(16) NOT NULL DEFAULT 'SMS' CHECK (channel IN ('SMS'))`
- `status` `VARCHAR(16) NOT NULL DEFAULT 'SENT' CHECK (status IN ('SENT', 'VERIFIED', 'EXPIRED', 'LOCKED'))`
- `attempts` `SMALLINT NOT NULL DEFAULT 0 CHECK (attempts >= 0)`
- `max_attempts` `SMALLINT NOT NULL DEFAULT 3 CHECK (max_attempts > 0)`
- `locked_until` `TIMESTAMPTZ`
- `verified_at` `TIMESTAMPTZ`
- `expires_at` `TIMESTAMPTZ NOT NULL`
- `created_at`, `updated_at` `TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
- **Constraints**:
  - `chk_otp_challenge_expiry`: `CHECK (expires_at > created_at)`
- **Indexes**:
  - `idx_otp_lookup` ON `(tenant_id, mobile_hash, created_at DESC)`
  - `idx_otp_challenge_tenant_venue` ON `(tenant_id, venue_id)`
  - `idx_otp_challenge_resource` ON `(tenant_id, resource_id)`
  - `idx_otp_challenge_expires_at` ON `(expires_at)`

---

### Flyway V007: Customer Session (`V007__customer_session.sql`)

#### 15. `customer_session`
Tracks the customer table session from OTP verification through staff confirmation, ordering, and closure.
- `id` `UUID PRIMARY KEY DEFAULT gen_random_uuid()`
- `tenant_id` `UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE`
- `venue_id` `UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE`
- `resource_id` `UUID NOT NULL REFERENCES resource(id) ON DELETE CASCADE`
- `qr_credential_id` `UUID REFERENCES qr_credential(id) ON DELETE SET NULL`
- `otp_challenge_id` `UUID REFERENCES otp_challenge(id) ON DELETE SET NULL`
- `mobile_hash` `VARCHAR(64) NOT NULL`
- `mobile_enc` `BYTEA`
- `state` `VARCHAR(32) NOT NULL DEFAULT 'PENDING_STAFF_CONFIRMATION'` — `CHECK (state IN ('PENDING_OTP', 'PENDING_STAFF_CONFIRMATION', 'ACTIVE', 'ENDED_MANUAL', 'ENDED_PAID', 'EXPIRED', 'REVOKED'))`
- `confirmed_by` `UUID REFERENCES app_user(id) ON DELETE SET NULL`
- `version` `BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0)` — JPA `@Version` optimistic lock
- `created_at`, `updated_at` `TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
- `activated_at` `TIMESTAMPTZ`
- `last_activity_at` `TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
- `expires_at` `TIMESTAMPTZ NOT NULL`
- `ended_at` `TIMESTAMPTZ`
- `end_reason` `VARCHAR(24)` — `CHECK (end_reason IS NULL OR end_reason IN ('MANUAL', 'PAID', 'IDLE', 'REJECTED', 'REVOKED'))`
- **Indexes**:
  - `uq_active_session_per_number`: `CREATE UNIQUE INDEX ... ON customer_session (tenant_id, venue_id, mobile_hash) WHERE state IN ('PENDING_STAFF_CONFIRMATION', 'ACTIVE')`
  - `idx_customer_session_tenant_venue_state` ON `(tenant_id, venue_id, state)`
  - `idx_customer_session_resource` ON `(tenant_id, resource_id)`
  - `idx_customer_session_qr_credential` ON `(qr_credential_id)`
  - `idx_customer_session_expires_at` ON `(expires_at)`
  - `idx_customer_session_last_activity` ON `(last_activity_at) WHERE state = 'ACTIVE'`

---

### Flyway V008: Menu Catalogue (`V008__menu_item.sql`)

#### 16. `menu_item`
Venue-scoped menu catalogue items with category, department, minor-unit price, and dietary tags.
- `id` `UUID PRIMARY KEY DEFAULT gen_random_uuid()`
- `tenant_id` `UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE`
- `venue_id` `UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE`
- `department_id` `UUID REFERENCES department(id) ON DELETE SET NULL`
- `name` `VARCHAR(120) NOT NULL`
- `description` `VARCHAR(500)`
- `price_paise` `BIGINT NOT NULL CHECK (price_paise >= 0)`
- `currency` `VARCHAR(3) NOT NULL DEFAULT 'INR'`
- `category` `VARCHAR(40) NOT NULL`
- `department` `VARCHAR(40) NOT NULL`
- `dietary_tags` `TEXT[] NOT NULL DEFAULT '{}'`
- `available` `BOOLEAN NOT NULL DEFAULT TRUE`
- `sort_order` `INT NOT NULL DEFAULT 0`
- `created_at`, `updated_at` `TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
- **Constraints**:
  - `uq_menu_item_tenant_venue_name`: `UNIQUE (tenant_id, venue_id, name)`
- **Indexes**:
  - `idx_menu_item_tenant_venue` ON `(tenant_id, venue_id)`
  - `idx_menu_item_tenant_venue_category` ON `(tenant_id, venue_id, category, available, sort_order)`
  - `idx_menu_item_department` ON `(tenant_id, venue_id, department)`
  - `idx_menu_item_dietary_tags` `USING GIN (dietary_tags)`

---

### Flyway V009: Server-Side Cart (`V009__server_side_cart.sql`)

#### 17. `server_side_cart`
- `id` `UUID PRIMARY KEY DEFAULT gen_random_uuid()`
- `tenant_id` `UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE`
- `venue_id` `UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE`
- `session_id` `UUID NOT NULL REFERENCES customer_session(id) ON DELETE CASCADE`
- `subtotal_paise` `BIGINT NOT NULL DEFAULT 0 CHECK (subtotal_paise >= 0)`
- `currency` `VARCHAR(3) NOT NULL DEFAULT 'INR'`
- `version` `BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0)`
- `created_at`, `updated_at` `TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
- **Constraints**: `uq_server_side_cart_session` `UNIQUE (session_id)`
- **Indexes**: `idx_server_side_cart_tenant_session`, `idx_server_side_cart_tenant_venue`

#### 18. `cart_item`
- `id` `UUID PRIMARY KEY DEFAULT gen_random_uuid()`
- `tenant_id` `UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE`
- `cart_id` `UUID NOT NULL REFERENCES server_side_cart(id) ON DELETE CASCADE`
- `menu_item_id` `UUID NOT NULL REFERENCES menu_item(id) ON DELETE RESTRICT`
- `quantity` `INT NOT NULL CHECK (quantity > 0 AND quantity <= 20)`
- `unit_price_paise` `BIGINT NOT NULL CHECK (unit_price_paise >= 0)`
- `line_total_paise` `BIGINT NOT NULL CHECK (line_total_paise >= 0)`
- `notes` `VARCHAR(200)`
- `created_at`, `updated_at` `TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
- **Constraints**: `uq_cart_item_cart_menu_item` `UNIQUE (cart_id, menu_item_id)`
- **Indexes**: `idx_cart_item_cart_id`, `idx_cart_item_tenant_cart`, `idx_cart_item_menu_item`

---

### Flyway V010: Customer Order & Order Item (`V010__customer_order_and_order_item.sql`)

#### 19. `customer_order`
- `id` `UUID PRIMARY KEY DEFAULT gen_random_uuid()`
- `tenant_id` `UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE`
- `venue_id` `UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE`
- `session_id` `UUID NOT NULL REFERENCES customer_session(id) ON DELETE CASCADE`
- `order_number` `VARCHAR(32)`
- `status` `VARCHAR(24) NOT NULL DEFAULT 'PLACED' CHECK (status IN ('PLACED', 'ACCEPTED', 'IN_PREPARATION', 'READY', 'SERVED', 'COMPLETED', 'CANCELLED'))` — original Sprint 2 constraint; V018 normalizes existing legacy values and enforces the Sprint 3 set.
- `total_paise` `BIGINT NOT NULL CHECK (total_paise >= 0)`
- `currency` `VARCHAR(3) NOT NULL DEFAULT 'INR'`
- `idempotency_key` `VARCHAR(64) NOT NULL`
- `placed_at` `TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
- `created_at`, `updated_at` `TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
- **Constraints**: `uq_customer_order_session_idempotency` `UNIQUE (session_id, idempotency_key)`
- **Indexes**: `idx_customer_order_tenant_venue_placed`, `idx_customer_order_tenant_session`, `idx_customer_order_tenant_status`

#### 20. `order_item`
- `id` `UUID PRIMARY KEY DEFAULT gen_random_uuid()`
- `tenant_id` `UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE`
- `order_id` `UUID NOT NULL REFERENCES customer_order(id) ON DELETE CASCADE`
- `menu_item_id` `UUID NOT NULL REFERENCES menu_item(id) ON DELETE RESTRICT`
- `name_snapshot` `VARCHAR(120) NOT NULL`
- `unit_price_paise` `BIGINT NOT NULL CHECK (unit_price_paise >= 0)`
- `quantity` `INT NOT NULL CHECK (quantity > 0)`
- `line_total_paise` `BIGINT NOT NULL CHECK (line_total_paise >= 0)`
- `department_snapshot` `VARCHAR(40)`
- `notes` `VARCHAR(200)`
- `created_at` `TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
- **Indexes**: `idx_order_item_order_id`, `idx_order_item_tenant_order`, `idx_order_item_menu_item`

---

## 5. Sprint 3 Migrations (V011–V019)

### Flyway V011: Order Workflow and Tickets (`V011__order_workflow_and_tickets.sql`)

- Extends `customer_order` with `status_changed_at`, cancellation/rejection reasons,
  and a `version` column for optimistic locking. The status check allows
  `PLACED`, `ACCEPTED`, `PREPARING`, `READY`, `SERVED`,
  `COMPLETED`, `REJECTED`, and `CANCELLED`.
- `order_status_history` stores tenant-scoped status transitions with an
  `actor_type` check (`CUSTOMER`, `STAFF`, `SYSTEM`) and an index on
  `(tenant_id, order_id, created_at)` (`idx_osh_order`).
- `department_ticket` stores department work per order, has a version column,
  a status check, and `uq_department_ticket_order_dept` on `(order_id, department)`.
  Queue and order lookups use `idx_ticket_queue` and `idx_ticket_order`.
- `ticket_item` links tickets to order items and uniquely constrains
  `(ticket_id, order_item_id)`; indexes are `idx_ticket_item_ticket` and
  `idx_ticket_item_tenant_ticket`.
- `staff_department` assigns users to departments with primary key
  `(tenant_id, user_id, department)` and index `idx_staff_department_tenant_dept`.

### Flyway V012: Payment and Webhook (`V012__payment_and_webhook.sql`)

- `payment` is tenant-, venue-, and session-scoped. It checks provider, status,
  method, positive `amount_paise`, nonnegative `refunded_paise`, and
  `refunded_paise <= amount_paise`; it has a version column.
- Payment idempotency uses `uq_payment_session_idempotency` on
  `(session_id, idempotency_key)` and `uq_payment_provider_payment_id` on
  `(provider, provider_payment_id)`. Partial unique index
  `uq_open_payment_per_session` permits only one `CREATED`/`PROCESSING` payment
  per session. Query indexes are `idx_payment_venue`,
  `idx_payment_tenant_session`, and `idx_payment_status_needs_review`.
- `payment_order_link` allocates positive payment amounts to orders, with
  `(payment_id, order_id)` as its primary key and index
  `idx_payment_order_link_tenant_order`.
- `webhook_event` checks provider and outcome values and has
  `uq_webhook_provider_event_id` on `(provider, provider_event_id)` and
  `idx_webhook_event_received_at`.

### Flyway V013: Refunds and Receipts (`V013__refund_and_receipt.sql`)

- `refund` is tenant- and venue-scoped, references a payment with delete
  restriction, checks positive amounts and supported statuses, prevents
  self-approval with `chk_refund_no_self_approval`, and has a version column.
  `uq_refund_idempotency_key` makes the idempotency key unique; queue and
  payment lookups use `idx_refund_queue` and `idx_refund_payment`.
- `receipt_counter` uses `(tenant_id, venue_id, day)` as its primary key and
  checks that `last_seq` is nonnegative.
- `receipt` stores receipt metadata and an object key, checks receipt kind against
  its required payment/refund reference, and uniquely constrains `receipt_no`.
  Tenant/session/payment lookups use `idx_receipt_tenant_session` and
  `idx_receipt_tenant_payment`.

### Flyway V014: Reconciliation and Notifications (`V014__reconciliation_and_notifications.sql`)

- `reconciliation_run` checks status and nonnegative counts, and enforces one
  run per tenant/date with `uq_reconciliation_tenant_date`; runs are indexed by
  `idx_reconciliation_tenant_started`.
- `notification` checks the supported notification kinds and uniquely constrains
  `source_event_id` with `uq_notification_source_event_id`; feeds use
  `idx_notification_tenant_venue_created`.
- `notification_read` has primary key `(notification_id, user_id)` and
  tenant/user lookup index `idx_notification_read_tenant_user`.

### Flyway V015: Settings, Feature Flags, and AI Log (`V015__settings_feature_flags_and_ai_log.sql`)

- `location_setting` is keyed by `(tenant_id, location_id)` and checks supported
  payment modes, auto-logout triggers, order cutoff rules, and a refund window
  from 0 through 90 days.
- `feature_flag` is keyed by `(tenant_id, location_id, flag)`; flags are limited
  to `ai.routing`, `ai.recommendations`, and `ai.chat`, and default to disabled.
- `ai_suggestion` stores tenant/venue-scoped advisory suggestion JSON, checks
  feature values, and indexes tenant, venue, feature, subject, and creation time.
  The index is named `idx_ai_suggestion_tenant_venue_subject`.

### Flyway V016: Stock Level (`V016__stock_level.sql`)

- `stock_level` is keyed by `(tenant_id, menu_item_id)`, references a menu item,
  and checks that `quantity >= 0`. Per the migration comment, no row represents
  unlimited stock.

### Flyway V017: Location Code (`V017__location_code.sql`)

- Adds nullable `location.location_code` as a forward-only schema follow-up.
- Existing locations remain valid with a `NULL` code. No uniqueness, format, or
  generation rule is introduced because none is defined in the available requirements.

### Flyway V018: Sprint 3 Data Integrity (`V018__sprint3_data_integrity.sql`)

- Maps legacy `customer_order.status` and `order_status_history` values from
  `IN_PREPARATION` to the TRD state `PREPARING`, then enforces the exact Sprint 3
  order-status set. V011 and earlier migrations remain unchanged.
- Adds composite candidate keys and tenant/location-scoped foreign keys for
  venue, session, resource, order, ticket, payment, refund, receipt, notification,
  settings, AI-suggestion, and stock relationships.
- Uses preflight checks and triggers for optional hierarchy references or
  cross-row relations that cannot be represented by the existing columns without
  changing delete semantics or adding redundant columns. A migration failure
  preserves all rows; operators must inspect and resolve reported mismatches
  before retrying. The migration does not silently delete or reassign records.
- Before applying V018/V019 to an existing environment, run the read-only
  [`db-sprint3-integrity-preflight.sql`](./db-sprint3-integrity-preflight.sql)
  query against that database.
  Investigate every relationship mismatch before deployment; legacy
  `IN_PREPARATION` rows are reported as expected normalization candidates.
  Back up the database and use the normal deployment procedure to apply Flyway.
  The preflight query never modifies data.

### Flyway V019: Nested Space Scope (`V019__space_hierarchy_scope.sql`)

- Replaces the single-column `space.parent_space_id` foreign key with a
  composite foreign key to `(tenant_id, location_id, id)`. The preflight aborts
  on existing cross-tenant/location parent links; the composite constraint
  enforces scope atomically and preserves cascading deletes.
- V019 is forward-only and leaves V018 unchanged.

### Sprint 3 operational seed and database verification

- `DemoSprint3SeedRunner` runs under `local`/`dev` only when
  `nexus.seed.demo-sprint3-enabled=true`. `application-local.yml` derives that
  setting from `DEMO_SPRINT3_SEED_ENABLED` (default `true` locally); the base
  application configuration defaults it to `false`.
- From the repository root, run the seed through application startup:
  `$env:DEMO_SPRINT3_SEED_ENABLED = "true"` then
  `mvn -f .\backend\pom.xml spring-boot:run "-Dspring-boot.run.profiles=local"`.
- Flyway migration, incremental-upgrade, entity/repository, constraint and seed
  integration tests can be run with:
  `mvn -f .\backend\pom.xml "-Dtest=FlywayMigrationIntegrationTest,Sprint3EntitiesRepositoriesAndSeedIntegrationTest,Sprint3ConstraintsAndOptimisticLockingIntegrationTest" test`.

## 6. Catalogue Seed Data (`db/seed/demo-catalogue-seed.json`)

- Contains **2 demo tenants**, **24 realistic menu items each** (48 items total):
  1. `Café Aroma Hospitality` (`Café Aroma — Indiranagar`, INR)
  2. `Spice Courtyard Kitchens` (`Spice Courtyard — Jubilee Hills`, INR)
- Categories covered: `Starters`, `Main Course`, `Snacks`, `Beverages`, `Desserts`.
- Dietary tags covered: `VEG`, `NON_VEG`, `VEGAN`, `GLUTEN_FREE`.
- Loaded idempotently by `DemoCatalogueSeedService` only when `spring.profiles.active=local` (or `dev`) AND `nexus.seed.demo-catalogue-enabled=true`. Never overwrites existing customer or catalogue rows.
=======
# VENUE NEXUS - Database Schema Specification (V1 to V4)

**Document Title:** Database Schema Specification (V1 to V4)  
**Version:** 0.2-DRAFT  
**Status:** DRAFT - awaiting approval by Rabeesh R  
**Owner:** Rithik Saran (Backend Lead) & Kavisharmitha (Phase 2 DB Lead)  
**Date:** 8 November 2026  

## Change Log
| Version | Date | Author | Description |
|---|---|---|---|
| 0.1-DRAFT | 6 November 2026 | Rithik Saran | Baseline draft specifying 12 tables across Flyway migrations V1–V4, constraints, indexes, audit_log requirements, and review items for Kavisharmitha. |
| 0.2-DRAFT | 8 November 2026 | Rithik Saran & Kavisharmitha | Added audit_chain counter table specification and backstop unique index on audit_log (COALESCE(tenant_id, all-zero UUID), sequence); updated Review Items for Kavisharmitha per Team Lead review note. |

---

## 1. Schema Conventions & Data Rules

1. **UUID Primary Keys:** All tables use UUID primary keys (`UUIDv7` recommended by schema specification; standard UUIDv4 acceptable).
2. **Tenant Partitioning:** Every tenant-owned table contains `tenant_id UUID NOT NULL` (with platform-level exceptions only where explicitly noted, e.g., `PLATFORM_ADMIN` users).
3. **UTC Timestamps:** All timestamps use `TIMESTAMPTZ` and are stored strictly in UTC (`createdAt`, `updatedAt`).
4. **Hashed Secrets:** Passwords, refresh tokens, and QR tokens are stored strictly as cryptographic hashes (BCrypt/Argon2 for passwords; SHA-256 for tokens). Plaintext secrets are forbidden in the database.
5. **No Hibernate DDL in Shared Environs:** `ddl-auto=none` is enforced. Schema changes are applied exclusively via forward-only Flyway migrations.
6. **No SQL in Phase 1:** Phase 1 defines this specification. Physical SQL migration files (`V1__...sql` to `V4__...sql`) are authored in Phase 2 by Kavisharmitha.

---

## 2. Table Specifications Across Migrations

### 2.1 Flyway V1: Tenant and Venue Hierarchy

#### Table 1: `tenant`
Represents an onboarded customer/business account.
- `id` UUID PRIMARY KEY
- `name` VARCHAR(150) NOT NULL
- `status` VARCHAR(30) NOT NULL — Permitted values: `ACTIVE`, `SUSPENDED`
- `branding` JSONB NULL — Optional logo URL, primary color, theme settings
- `created_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- `updated_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- *Indexes:* `idx_tenant_status` ON (`status`)

#### Table 2: `organisation`
Business grouping or brand inside a tenant.
- `id` UUID PRIMARY KEY
- `tenant_id` UUID NOT NULL REFERENCES `tenant(id)` ON DELETE RESTRICT
- `name` VARCHAR(150) NOT NULL
- `status` VARCHAR(30) NOT NULL DEFAULT 'ACTIVE'
- `created_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- `updated_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- *Constraints:* UNIQUE (`tenant_id`, `name`)
- *Indexes:* `idx_org_tenant` ON (`tenant_id`)

#### Table 3: `location`
Physical operating branch or site.
- `id` UUID PRIMARY KEY
- `tenant_id` UUID NOT NULL REFERENCES `tenant(id)` ON DELETE RESTRICT
- `organisation_id` UUID NOT NULL REFERENCES `organisation(id)` ON DELETE RESTRICT
- `name` VARCHAR(150) NOT NULL
- `time_zone` VARCHAR(50) NOT NULL — e.g., `Asia/Kolkata`, `UTC`
- `currency` VARCHAR(3) NOT NULL — ISO 4217, e.g., `INR`, `USD`
- `status` VARCHAR(30) NOT NULL DEFAULT 'ACTIVE'
- *Note:* Additional location settings (payment mode [CR-02], auto-logout trigger [CR-05]) deferred to post-V4 migrations per CR specifications.
- `created_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- `updated_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- *Indexes:* `idx_location_tenant_org` ON (`tenant_id`, `organisation_id`)

#### Table 4: `space`
Physical hierarchical areas within a location (Building -> Floor -> Zone).
- `id` UUID PRIMARY KEY
- `tenant_id` UUID NOT NULL REFERENCES `tenant(id)` ON DELETE RESTRICT
- `location_id` UUID NOT NULL REFERENCES `location(id)` ON DELETE RESTRICT
- `parent_id` UUID NULL REFERENCES `space(id)` ON DELETE CASCADE
- `type` VARCHAR(30) NOT NULL — Permitted values: `BUILDING`, `FLOOR`, `ZONE`
- `name` VARCHAR(100) NOT NULL
- `created_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- `updated_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- *Indexes:* `idx_space_loc_parent` ON (`tenant_id`, `location_id`, `parent_id`)

#### Table 5: `department`
Operating division within a location (kitchen, bar, housekeeping, etc.).
- `id` UUID PRIMARY KEY
- `tenant_id` UUID NOT NULL REFERENCES `tenant(id)` ON DELETE RESTRICT
- `location_id` UUID NOT NULL REFERENCES `location(id)` ON DELETE RESTRICT
- `name` VARCHAR(100) NOT NULL
- `type` VARCHAR(50) NOT NULL — e.g., `FLOOR_SERVICE`, `KITCHEN`, `BAR`, `HOUSEKEEPING`, `MAINTENANCE`, `FRONT_DESK`, `OTHER`
- `created_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- `updated_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- *Constraints:* UNIQUE (`tenant_id`, `location_id`, `name`)
- *Indexes:* `idx_department_loc` ON (`tenant_id`, `location_id`)

---

### 2.2 Flyway V2: Staff Identity and Token Management

#### Table 6: `app_user`
Staff accounts and platform administrative users.
- `id` UUID PRIMARY KEY
- `tenant_id` UUID NULL REFERENCES `tenant(id)` ON DELETE RESTRICT — Nullable *only* for `PLATFORM_ADMIN`
- `organisation_id` UUID NULL REFERENCES `organisation(id)` ON DELETE SET NULL
- `location_id` UUID NULL REFERENCES `location(id)` ON DELETE SET NULL
- `department_id` UUID NULL REFERENCES `department(id)` ON DELETE SET NULL
- `email` VARCHAR(255) NOT NULL — Case-insensitive unique
- `password_hash` VARCHAR(255) NOT NULL — BCrypt or Argon2id hash
- `display_name` VARCHAR(100) NOT NULL
- `role` VARCHAR(50) NOT NULL — `PLATFORM_ADMIN`, `TENANT_ADMIN`, `VENUE_MANAGER`, `SUPERVISOR`, `STAFF`
- `status` VARCHAR(30) NOT NULL DEFAULT 'ACTIVE' — `ACTIVE`, `SUSPENDED`, `LOCKED`
- `availability` VARCHAR(30) NOT NULL DEFAULT 'AVAILABLE'
- `failed_login_count` INT NOT NULL DEFAULT 0
- `lock_timestamp` TIMESTAMPTZ NULL
- `last_login_at` TIMESTAMPTZ NULL
- `created_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- `updated_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- *Constraints:* UNIQUE (LOWER(email))
- *Indexes:*
  - `idx_user_tenant_role` ON (`tenant_id`, `role`)
  - `idx_user_loc_dept` ON (`tenant_id`, `location_id`, `department_id`)

#### Table 7: `refresh_token`
Opaque hashed refresh tokens with family tracking for reuse detection.
- `id` UUID PRIMARY KEY
- `user_id` UUID NOT NULL REFERENCES `app_user(id)` ON DELETE CASCADE
- `token_hash` VARCHAR(64) NOT NULL — SHA-256 hex hash of plain token
- `family_id` UUID NOT NULL — Tracks token lineage for reuse detection
- `expiry_at` TIMESTAMPTZ NOT NULL
- `revoked_at` TIMESTAMPTZ NULL
- `replaced_by_hash` VARCHAR(64) NULL
- `created_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- *Constraints:* UNIQUE (`token_hash`)
- *Indexes:* `idx_refresh_user_family` ON (`user_id`, `family_id`)

---

### 2.3 Flyway V3: Resource Registry and QR Identity

#### Table 8: `resource`
Physical venue objects (tables, rooms, counters, seats, desks, beds, equipment).
- `id` UUID PRIMARY KEY
- `tenant_id` UUID NOT NULL REFERENCES `tenant(id)` ON DELETE RESTRICT
- `location_id` UUID NOT NULL REFERENCES `location(id)` ON DELETE RESTRICT
- `space_id` UUID NULL REFERENCES `space(id)` ON DELETE SET NULL
- `department_id` UUID NULL REFERENCES `department(id)` ON DELETE SET NULL
- `code` VARCHAR(50) NOT NULL — e.g. `T12`, `R305`
- `display_name` VARCHAR(100) NOT NULL — e.g. `Table 12 (Window)`
- `type` VARCHAR(50) NOT NULL — `TABLE`, `ROOM`, `COUNTER`, `SEAT`, `DESK`, `BED`, `EQUIPMENT`, `OTHER`
- `status` VARCHAR(30) NOT NULL DEFAULT 'AVAILABLE' — `AVAILABLE`, `OCCUPIED`, `OUT_OF_SERVICE`
- `activation_policy` VARCHAR(50) NOT NULL DEFAULT 'ALWAYS_ACTIVE'
- `capabilities` JSONB NOT NULL DEFAULT '{}'::jsonb — Structured attributes (e.g. `{"capacity": 4, "outdoor": true}`)
- `created_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- `updated_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- *Constraints:* UNIQUE (`tenant_id`, `location_id`, `code`)
- *Indexes:* `idx_resource_loc_space` ON (`tenant_id`, `location_id`, `space_id`)

#### Table 9: `resource_qr`
Cryptographically unguessable QR identities bound to physical resources.
- `id` UUID PRIMARY KEY
- `tenant_id` UUID NOT NULL REFERENCES `tenant(id)` ON DELETE RESTRICT
- `resource_id` UUID NOT NULL REFERENCES `resource(id)` ON DELETE CASCADE
- `token_hash` VARCHAR(64) NOT NULL — SHA-256 hash of 128-bit random token
- `version` INT NOT NULL DEFAULT 1
- `status` VARCHAR(30) NOT NULL DEFAULT 'ACTIVE' — `ACTIVE`, `REVOKED`
- `issuing_user_id` UUID NOT NULL REFERENCES `app_user(id)` ON DELETE RESTRICT
- `revoked_at` TIMESTAMPTZ NULL
- `created_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- *Constraints:*
  - UNIQUE (`token_hash`)
  - Partial Unique Index enforcing **one active QR per resource**:
    `CREATE UNIQUE INDEX uq_resource_active_qr ON resource_qr (resource_id) WHERE status = 'ACTIVE';`
- *Indexes:* `idx_qr_token_hash` ON (`token_hash`)

---

### 2.4 Flyway V4: Platform Foundations (Audit, Idempotency, Outbox)

#### Table 10: `audit_chain` [PROPOSED]
Maintains the sequence counter and cryptographic chain tip per tenant at the database level.
- `chain_key` UUID PRIMARY KEY — Tenant ID; or fixed all-zero UUID (`00000000-0000-0000-0000-000000000000`) for the platform chain (`tenant_id IS NULL`)
- `last_sequence` BIGINT NOT NULL DEFAULT 0 — Last allocated monotonic sequence number (starts at 0 before any events)
- `last_hash` TEXT NOT NULL — SHA-256 hash of the latest committed audit record in the chain (genesis: 64 hexadecimal zeros)
- *Concurrency & Locking Rule:* Every call to `record()` runs in ONE database transaction:
  1. `INSERT INTO audit_chain (chain_key, last_sequence, last_hash) VALUES (?, 0, '000...000') ON CONFLICT (chain_key) DO NOTHING;`
  2. `SELECT last_sequence, last_hash FROM audit_chain WHERE chain_key = ? FOR UPDATE;` (acquires an exclusive row lock on the tenant's chain row)
  3. Next sequence = `last_sequence + 1`
  4. Compute row hash using `last_hash` as `prev_hash`
  5. `INSERT INTO audit_log (...)`
  6. `UPDATE audit_chain SET last_sequence = ?, last_hash = ? WHERE chain_key = ?;`
  Simultaneous callers for the same tenant wait in line at the row lock, guaranteeing gapless monotonic sequences (1, 2, 3...) without duplicates or chain forking. A transaction rollback reverts the counter advancement cleanly.
- *Anti-Pattern Prohibited:* A PostgreSQL `SEQUENCE` object must **not** be used (causes unrecoverable sequence gaps on rollbacks and does not partition per tenant).

#### Table 11: `audit_log`
Append-only, tamper-evident hash-chained audit ledger.
- `id` UUID PRIMARY KEY
- `tenant_id` UUID NULL REFERENCES `tenant(id)` ON DELETE RESTRICT — Nullable *only* for platform-level events
- `user_id` UUID NULL REFERENCES `app_user(id)` ON DELETE SET NULL
- `sequence` BIGINT NOT NULL — Monotonically increasing per-tenant sequence number (starts at 1)
- `event_type` VARCHAR(100) NOT NULL — e.g. `AUTH_LOGIN`, `QR_REVOKED`
- `outcome` VARCHAR(30) NOT NULL — `SUCCESS`, `FAILURE`
- `trace_id` VARCHAR(100) NOT NULL
- `ip_hash` VARCHAR(64) NULL — SHA-256 hash of client IP
- `details` JSONB NOT NULL DEFAULT '{}'::jsonb — Sanitized metadata without secrets
- `occurred_at` TIMESTAMPTZ NOT NULL
- `prev_hash` VARCHAR(64) NOT NULL — SHA-256 hash of previous row in chain (genesis: 64 zeros)
- `hash` VARCHAR(64) NOT NULL — SHA-256 hash of canonical event string + prev_hash
- *Backstop Constraint & Indexes:*
  - Backstop Unique Index:
    `CREATE UNIQUE INDEX uq_audit_log_tenant_seq ON audit_log (COALESCE(tenant_id, '00000000-0000-0000-0000-000000000000'::uuid), sequence);`
  - Traversal Index:
    `CREATE INDEX idx_audit_log_tenant_seq_asc ON audit_log (COALESCE(tenant_id, '00000000-0000-0000-0000-000000000000'::uuid), sequence ASC);`
- *Security Privilege:* The application database user must be granted strictly `INSERT` and `SELECT` privileges on `audit_log` (no `UPDATE`, no `DELETE`).

#### Table 12: `idempotency_record`
Guarantees at-most-once processing for mutating operations.
- `id` UUID PRIMARY KEY
- `idempotency_key` VARCHAR(255) NOT NULL
- `scope` VARCHAR(100) NOT NULL — e.g., `tenant:{tenant_id}:resource`
- `actor_type` VARCHAR(50) NOT NULL — `STAFF`, `CUSTOMER`, `SYSTEM`
- `actor_id` VARCHAR(100) NOT NULL
- `request_hash` VARCHAR(64) NOT NULL — SHA-256 hash of request body
- `processing_status` VARCHAR(30) NOT NULL — `PROCESSING`, `COMPLETED`, `FAILED`
- `stored_response` JSONB NULL
- `expiry_at` TIMESTAMPTZ NOT NULL
- `created_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- *Constraints:* UNIQUE (`scope`, `idempotency_key`)
- *Indexes:* `idx_idempotency_expiry` ON (`expiry_at`)

#### Table 13: `outbox_event`
Transactional outbox ensuring at-least-once domain event publication.
- `id` UUID PRIMARY KEY
- `tenant_id` UUID NULL REFERENCES `tenant(id)` ON DELETE RESTRICT
- `location_id` UUID NULL REFERENCES `location(id)` ON DELETE RESTRICT
- `event_type` VARCHAR(100) NOT NULL
- `aggregate_type` VARCHAR(100) NOT NULL
- `aggregate_id` VARCHAR(100) NOT NULL
- `payload` JSONB NOT NULL
- `publication_status` VARCHAR(30) NOT NULL DEFAULT 'PENDING' — `PENDING`, `PUBLISHED`, `FAILED`
- `attempts` INT NOT NULL DEFAULT 0
- `published_at` TIMESTAMPTZ NULL
- `created_at` TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
- *Indexes:* `idx_outbox_pending` ON (`publication_status`, `created_at`) WHERE publication_status = 'PENDING'

---

## 3. Review Items for Kavisharmitha (Phase 2 Lead)

Kavisharmitha is responsible for authoring the physical Flyway SQL migrations (`V1__...sql` to `V4__...sql`) and JPA entity mappings in Phase 2. Please review and ensure the following points are incorporated:

1. **`audit_chain` Counter Table & Sequence Locking:**
   - In Flyway V4, author the `audit_chain` table:
     ```sql
     CREATE TABLE audit_chain (
         chain_key UUID PRIMARY KEY,
         last_sequence BIGINT NOT NULL DEFAULT 0,
         last_hash TEXT NOT NULL
     );
     ```
   - Do **NOT** use a PostgreSQL `SEQUENCE` object. Sequences increment outside transactions, generating unrecoverable gaps on rollbacks and lacking per-tenant isolation.
   - The application manages sequence progression by locking the chain row with `SELECT ... FOR UPDATE` in a single transaction, computing hash, inserting `audit_log`, and updating `audit_chain`.
2. **`audit_log` Backstop Unique Index:**
   - Enforce sequence uniqueness per tenant across both tenant and platform chains using a single COALESCE expression index:
     ```sql
     CREATE UNIQUE INDEX uq_audit_log_tenant_seq
         ON audit_log (COALESCE(tenant_id, '00000000-0000-0000-0000-000000000000'::uuid), sequence);
     ```
   - Add traversal index:
     ```sql
     CREATE INDEX idx_audit_log_tenant_seq_asc
         ON audit_log (COALESCE(tenant_id, '00000000-0000-0000-0000-000000000000'::uuid), sequence ASC);
     ```
3. **Replace Phase 1 Test Fixture with Flyway V4:**
   - Note that Flyway V4 does not exist on `develop` during Phase 1. For Phase 1 testing, a clearly labelled test fixture was authored at `src/test/resources/schema-audit-test-fixture.sql`.
   - When authoring Flyway migration `V4__platform_foundations.sql` in Phase 2, Kavisharmitha must match these exact table definitions and replace the test fixture with the production Flyway migration.
4. **`audit_log` Table Permissions:**
   - In production and migration provisioning scripts, ensure `GRANT INSERT, SELECT ON audit_log TO venue_app_user;` and strictly withhold `UPDATE` and `DELETE`.
   - Ensure `GRANT INSERT, SELECT, UPDATE ON audit_chain TO venue_app_user;` (withholding `DELETE`).
5. **`resource_qr` Partial Unique Index:**
   - Ensure the partial index `WHERE status = 'ACTIVE'` is implemented exactly as specified so reissuing a QR can revoke the old record and insert the new active record within the same transaction:
     `CREATE UNIQUE INDEX uq_resource_active_qr ON resource_qr (resource_id) WHERE status = 'ACTIVE';`
6. **Case-Insensitive Email Uniqueness:**
   - Use `CREATE UNIQUE INDEX uq_app_user_email_lower ON app_user (LOWER(email));`
7. **No SQL in Phase 1:**
   - Phase 1 does not commit production Flyway `.sql` migration files. All physical DDL migration scripts are owned by Phase 2.
>>>>>>> origin/develop
