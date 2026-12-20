# VENUE NEXUS — Sprint 3 Phase 3 Integration & TL Handover Guide

**Scope:** Backend Phase 3 — Steffina's Steps `3.1` to `3.6` inside `sprint3/phase3/
**Build & Runtime:** Java 21, Spring Boot `3.3.4` (Maven offline baseline; upgrade to `3.5.x` on online merged repo), PostgreSQL 16 + Flyway (`V1–V15` in merged repo), Redis, Keycloak (OIDC), Redpanda

---

## 1. Completed Sprint 3 Features (Tasks 01–06)

### Task 01 — Role & Permission Matrix + Keycloak Realm (`TR-3-14`, `task 8.11`)
- **`StaffPermission` & `RolePermissionMatrix`** (`com.venuenexus.security`): Maps all 11 Sprint 3 permissions (`ORDER_MANAGE`, `TICKET_WORK`, `PAYMENT_VIEW`, `PAYMENT_SETTLE_OFFLINE`, `REFUND_REQUEST`, `REFUND_APPROVE`, `OPS_RECOVER`, `OPS_VIEW`, `SETTINGS_MANAGE`, `AI_ADMIN`, `STOCK_MANAGE`) to `STAFF`, `SUPERVISOR`, `VENUE_MANAGER`, `TENANT_ADMIN`, and `PLATFORM_ADMIN` matching TRD TR-3-14.
- **`KeycloakJwtAuthenticationConverter`**: Expands the JWT `roles` claim into `ROLE_*` and matrix-allowed permission `GrantedAuthority` instances (intersecting with explicit `permissions` claim entries when present to prevent privilege escalation).
- **Keycloak Realm Export (`infra/keycloak/realm-venue-nexus.json`)**: Added `venue-nexus-api` client roles, composite realm-role mappings, and `permissions` protocol mapper in `venue-nexus-claims` while preserving conditional TOTP MFA for `PLATFORM_ADMIN`, `TENANT_ADMIN`, and `VENUE_MANAGER`.
- **Tests (`PermissionMatrixTest`, `RealmExportTest`)**: Assert every granted and empty cell of the 11×5 matrix, privilege-escalation rejection, and Keycloak realm JSON parity.

### Task 02 — Payment-in-Flight Guard & Startup Secret Validator (`FR-3-10`, `TR-3-5`, `TRD §6`)
- **`ErrorCode`**: Added Sprint 3 error codes (`PAYMENT_FAILED`, `PAYMENT_IN_FLIGHT`, `ORDER_NOT_PAYABLE`, `WEBHOOK_SIGNATURE_INVALID`, `INVALID_ORDER_TRANSITION`, `REFUND_NOT_ALLOWED`, `REFUND_WINDOW_EXPIRED`, `REFUND_EXCEEDS_PAID`, `FEATURE_DISABLED`, `ORDER_VIEW_EXPIRED`).
- **`PaymentInFlightGuard`** (`com.venuenexus.session.service`): Reads DB `PROCESSING` payment state via `PaymentStatusQueryPort`, exposes `isPaymentInFlight`, `assertNoPaymentInFlight`, `lockSessionAndAssertNoPaymentInFlight`, `guardNewOrder`, and `guardOrderCancellation`.
- **Pessimistic Row Locking & Guards (`SessionServiceImpl`, `CustomerSessionRepository`)**:
  - `CustomerSessionRepository.lockByTenantIdAndId` acquires `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`).
  - `endManual`, `endAfterPayment`, `expireIdle`, and `expireActiveSingle` lock the session row and block (`409 PAYMENT_IN_FLIGHT`) or skip idle expiry when a payment is `PROCESSING` (`CREATED` does not block).
  - `SessionServiceImpl.lockActiveSessionForCheckout` provides the shared lock hook for `checkout-started` and rejects non-`ACTIVE` sessions (`SESSION_NOT_ACTIVE`).
  - `ActiveSessionExpiryJob` and `SessionActivityFilter` skip idle/absolute expiry while `PROCESSING` payments exist.
- **`NexusSecretsStartupValidator` & `NexusSprint3Properties`**:
  - Rejects `rzp_live_` in `RAZORPAY_KEY_ID` in **every** profile.
  - Outside `local`/`test`: refuses `nexus.payment.provider=fake`, enforces ≥ 32 characters on `SESSION_CREDENTIAL_SIGNING_KEY`, `ORDER_VIEW_SIGNING_KEY`, `AI_SERVICE_TOKEN`, and `RAZORPAY_WEBHOOK_SECRET`, and enforces non-empty + `rzp_test_` prefix (no 32-char requirement) on `RAZORPAY_KEY_ID` and non-empty `RAZORPAY_KEY_SECRET`. Exception messages never reveal secret values.
  - Updated `application.yml` and `.env.example` with all TRD Section 6 properties and environment variables.
- **Tests (`PaymentInFlightAndSecretsTest`)**: Covers `T-SES-06`, `T-SES-07`, `T-SES-08`, `T-PAY-11`, `T-CFG-01`, and concurrent `endManual` vs `lockActiveSessionForCheckout`.

### Task 03 — Automatic Logout & 10-Minute Credential Handoff (`FR-3-11`, `TR-3-5`)
- **`TransactionCompleteHandler`**: Invoked inside the `PAID` transaction; calls `SessionService.endAfterPayment` only when `location_setting.auto_logout_trigger == 'TRANSACTION_COMPLETE'` (default), `outstanding == 0`, no payment is `PROCESSING`, and session is `ACTIVE`. No-ops cleanly if already `CLOSED` (late payment) or `ORDER_PLACED`.
- **`SessionServiceImpl.endAfterPayment`**: Idempotently transitions `ACTIVE -> CLOSED` (`EndReason.PAID`), writes audit `SESSION_CLOSED_AUTO` and outbox `session.paid_closed`, clears cart, invokes `OrderCompletionPort.completeServedOrders`, and registers post-commit `PAID_HANDOFF` marker in Redis (`nexus.session.handoff-grace-minutes = 10`).
- **10-Minute Grace Handoff (`SessionActivityFilter`, `CustomerSessionController`)**:
  - Original session credential remains accepted **only** on `GET /api/v1/customer/session` and `GET /api/v1/customer/payments/{id}` during the 10-minute grace window from `endedAt`.
  - Falls back to database (`CLOSED` + `PAID` + `endedAt + 10m`) when the Redis `PAID_HANDOFF` marker is absent or Redis is unavailable.
  - Other customer routes return `401 SESSION_NOT_ACTIVE`; after grace expiry all session-credential routes are refused.
- **Tests (`AutoLogoutAndHandoffTest`)**: Covers `T-PAY-12`, webhook-then-confirm, confirm-then-webhook, double delivery, Redis outage DB fallback, non-zero outstanding preservation, `ORDER_PLACED` no-op, and grace expiry.

### Task 04 — Order-View Token & `OrderViewFilter` (`FR-3-12`, `TR-3-6`)
- **`OrderViewTokenService`**: Deterministically signs HS256 JWTs (`typ=order_view`, `sid`, `tid`, `jti=<sid>:ov`, `exp = ended_at + 120m`) using `ORDER_VIEW_SIGNING_KEY`; repeated handoff calls return the identical token. Pins `HS256` and rejects `alg=none` (`JWTParser` dispatch), wrong `typ`, tampered, or expired tokens with `401 ORDER_VIEW_EXPIRED`.
- **`OrderViewFilter` & `SecurityConfig`**:
  - Routes `typ=order_view` Bearer tokens (never query params) via `SessionActivityFilter`, permitting **only** `GET /api/v1/customer/orders`, `GET /api/v1/customer/orders/{id}`, `GET /api/v1/customer/receipts`, and `GET /api/v1/customer/receipts/{id}`. All other routes return `401 SESSION_NOT_ACTIVE`.
  - Populates unified `CustomerSessionContext.CustomerSessionPrincipal(..., readOnly = true)` and never calls `touchActivity`.
  - Checks `RedisSessionRevocationService.isOrderViewRevoked(jti)` fail-closed (`401 ORDER_VIEW_EXPIRED` if revoked or Redis is unreachable).
- **Revocation (`POST /api/v1/staff/sessions/{id}/order-view/revoke`)**: Protected by `@PreAuthorize("hasAuthority('OPS_RECOVER')")`, requires `reason`, enforces tenant/venue scope, audits `RECOVERY_ACTION`, and adds `jti` to Redis revocation set until `exp`.
- **Tests (`OrderViewTokenAndFilterTest`)**: Covers `T-OVC-01`, `T-OVC-02`, `T-OVC-03`, `T-OPS-06`, tampered/`alg=none`/wrong-`typ` tokens, Redis outage fail-closed behavior, and cross-session 404 concealment.

### Task 05 — AI Flags, Location Settings & Supervisor Recovery (`TR-3-11`, `TR-3-13`, `TRD §5.6–5.7`)
- **AI Feature Flags (`StaffAiFlagsController`, `AiFlagsService`, `FeatureFlag`, `FeatureFlagRepository`)**:
  - `GET /api/v1/staff/ai/flags?locationId=` and `PUT /api/v1/staff/ai/flags` guarded by `@PreAuthorize("hasAuthority('AI_ADMIN')")`.
  - Supports `ai.routing`, `ai.recommendations`, `ai.chat` (defaults OFF when no DB row exists), tenant/platform admin scoping, cross-tenant `404`, and audits `AI_FLAG_CHANGED`.
- **Location Settings (`StaffLocationSettingsController`, `LocationSettingsService`, `LocationSetting`, `LocationSettingRepository`)**:
  - `GET /api/v1/staff/settings/location?locationId=` and `PUT /api/v1/staff/settings/location` guarded by `@PreAuthorize("hasAuthority('SETTINGS_MANAGE')")`.
  - Validates `refundWindowDays` (`0..90`), `autoLogoutTrigger` (`TRANSACTION_COMPLETE | ORDER_PLACED`), `orderCutoffRule` (`UNTIL_ACCEPTED`), and read-only `paymentMode` (`PAY_ANY_TIME`); returns `400` on invalid values, `404` cross-tenant, `403` wrong venue; defaults cleanly when row absent; audits `SETTINGS_CHANGED`.
- **Supervisor Recovery (`POST /api/v1/staff/sessions/{id}/close`)**:
  - Guarded by `@PreAuthorize("hasAuthority('OPS_RECOVER')")`, requires `reason`, enforces tenant (`404`) and venue (`403`) scope.
  - Consults `PaymentStatusQueryPort.resolveBeforeClose` when a payment is `PROCESSING`; closes (`EndReason.REVOKED`) only when confirmed `NOT_CAPTURED` and cleared out of `PROCESSING`, refusing `CAPTURED` or `UNKNOWN` with `409 PAYMENT_IN_FLIGHT`. Audits `RECOVERY_ACTION` and preserves unpaid orders.
- **Tests (`FlagsSettingsAndRecoveryTest`)**: Covers `T-AI-05`, `T-OPS-04`, settings validation/defaults/audits, `403`, and cross-tenant `404`.

### Task 06 — Notifications, Live Operations & `T-SEC-02` (`TR-3-11`, `TR-3-12`)
- **`NotificationProjection` & Entities (`NotificationEntity`, `NotificationRead`, repositories)**:
  - Projects `order.placed`, `ticket.ready`, `payment.failed`, `refund.requested`, `payment.captured` (`needsReview=true`), and `payment.needs_review` with audience hierarchy (`STAFF_ALL`, `ROLE:SUPERVISOR`, `ROLE:VENUE_MANAGER`), idempotent via unique `source_event_id`.
  - Resolves table labels via `ResourcePort`; stores zero customer PII/contact fields; treats Redis unread counter strictly as best-effort cache.
- **`NotificationQueryService` & `StaffNotificationController`**:
  - `GET /api/v1/staff/notifications` and `POST /api/v1/staff/notifications/{id}/read` filtered by tenant, permitted venues, and role audience hierarchy (`TENANT_ADMIN` / `VENUE_MANAGER` > `SUPERVISOR` > `STAFF`).
- **`OpsLiveService`, `SessionLiveMetricsReader` & `StaffOpsController`**:
  - `GET /api/v1/staff/ops/live?venueId=` (`OPS_VIEW`, 5-second Redis cache keyed by tenant + venue, computes "today" in venue timezone defaulting to `Asia/Kolkata`).
  - `GET /api/v1/staff/ops/attention?venueId=` (`OPS_VIEW`).
  - Respects ArchUnit rule (`onlySessionServiceUsesCustomerSessionRepository`) via `SessionLiveMetricsReader`.
- **ArchUnit + `Sprint3SecurityMatrixTest` (`T-SEC-02`)**:
  - Parameterized `403` coverage across every Sprint 3 `/api/v1/staff/**` endpoint and every unauthorized role, plus automatic endpoint discovery check asserting no new staff endpoint is missing from the security test matrix.
  - Added ArchUnit guard preventing `com.razorpay..` or `..payment.repository..` dependencies outside `..payment..`.
- **Tests (`NotificationsAndOpsTest`, `Sprint3SecurityMatrixTest`, `Stage1ArchitectureTest`)**.

---

## 2. Existing Stand-In Implementations (`com.venuenexus.standalone`)

All stand-ins are isolated in `com.venuenexus.standalone` and registered conditionally via `@ConditionalOnMissingBean` in `StandInPortsConfig` (or `@Profile({"standalone", "test"})`) so real beans automatically replace them on merge:

| Stand-In Class | Port / Interface | Current Standalone Behaviour |
|---|---|---|
| `StandInPortsConfig` | Bean factory | Wires stand-in port adapters only when real teammate beans are absent |
| `StandInPaymentStatusQueryPort` | `PaymentStatusQueryPort` | `hasProcessingPayment` -> `false`; `resolveBeforeClose` -> `UNKNOWN` (safe refusal) |
| `StandInOrderCompletionPort` | `OrderCompletionPort` | No-op until `OrderCompletionService` is wired |
| `StandInLocationDirectoryPort` | `LocationDirectoryPort` | Returns empty location lists/optionals (mocked in tests) |
| `StandInOpsDataQueryPort` | `OpsDataQueryPort` | Returns zeroed metrics and empty attention list |
| `StandInCartPort` | `CartPort` | In-memory tracking / no-op (`@Profile({"standalone","test"})`) |
| `StandInSessionBillPort` | `SessionBillPort` | Configurable in-memory map (`@Profile({"standalone","test"})`) |
| `JdbcAuditPort` | `AuditPort` | Stand-in SQL writer (`@Profile({"standalone","test"})`) |
| `JdbcOutboxPort` | `OutboxPort` | Stand-in SQL writer (`@Profile({"standalone","test"})`) |
| `JdbcResourcePort` | `ResourcePort` | Stand-in SQL reader (`@Profile({"standalone","test"})`) |
| `db/standalone/V001`, `V002` | Schema stand-ins | Standalone tables for tests when `V1–V15` are not on classpath |

---

## 3. Dependencies on Other Teams / Phases

| Owner / Phase | Dependency Required for Integration | Consumers in `sprint3/phase3` |
|---|---|---|
| **Kavisharmitha (DB)** | Flyway migrations `V1`–`V15` (`location`, `customer_session`, `customer_order`, `payment`, `refund`, `notification`, `notification_read`, `location_setting`, `feature_flag`, `department_ticket`, `reconciliation_run`) + Sprint 2 `V011` collision resolution | JPA entities (`CustomerSession`, `FeatureFlag`, `LocationSetting`, `NotificationEntity`, `NotificationRead`) & query adapters |
| **Monisha (Payment)** | `PaymentStatusQueryPort` implementation, `SessionBillPort` subtracting `PAID` payments, calling `SessionServiceImpl.lockActiveSessionForCheckout` in `checkout-started`, calling `TransactionCompleteHandler.onTransactionComplete` inside `PAID` txn, returning `orderViewToken` on `GET /customer/payments/{id}` and `POST /confirm` | `PaymentInFlightGuard`, `SessionServiceImpl`, `TransactionCompleteHandler`, `OrderViewTokenService` |
| **Ashwin (Orders & Tickets)** | Calling `PaymentInFlightGuard.guardNewOrder` & `guardOrderCancellation`, implementing `OrderCompletionPort` (`OrderCompletionService`), customer order/receipt read controllers reading `CustomerSessionContext` (`readOnly` flag), and `OpsDataQueryPort` order/ticket metrics | `PaymentInFlightGuard`, `SessionServiceImpl`, `OrderViewFilter`, `OpsLiveService` |
| **Rithik (Platform & Contracts)** | Kafka/Redpanda `@KafkaListener` dispatching events to `NotificationProjection.project(...)`, updated `OutboxRelay` topic routing (`payment.*`, `refund.*`, `ticket.*`), Kong routes/CSP/rate limits, `AuditLogService` / `ErrorCode` unification | `NotificationProjection`, `OutboxPort`, `ErrorCode` |

---

## 4. Exact Integration Work Required from Team Lead / Integrator

1. **Merge & Baseline Unification:**
   - Merge `sprint3/phase3` classes into the unified backend repository (`Spring Boot 3.5.x`, Java 21) and remove/exclude `com.venuenexus.standalone.*` and `db/standalone/*` in production builds.
   - Replace `Stage1` stand-in `common` (`ApiError`, `ApiException`, `ErrorCode`, `GlobalExceptionHandler`, `TraceIdFilter`) with the shared Sprint 1 `com.venuenexus.common.*` classes (adding the new Sprint 3 `ErrorCode` enum values).
2. **Database Schema Reconciliation:**
   - Resolve the `V011` migration numbering clash between Sprint 2 Phase 5 (`V011__phase5_otp_qr_and_session_alignment.sql`) and Sprint 3 TRD `V011` (Order Workflow & Tickets).
   - Ensure `customer_session` state values (`PENDING_STAFF_CONFIRMATION`, `ACTIVE`, `CLOSED` vs 7-state `ENDED_*`) and end timestamp column (`ended_at` used in Sprint 2/3 code vs `closed_at` referenced in Sprint 3 docs) are aligned across entities and migrations.
3. **Wire Cross-Module Adapters & Hooks:**
   - Implement `PaymentStatusQueryPort` (`hasProcessingPayment`, `resolveBeforeClose`), `LocationDirectoryPort` (backed by `location` repository), `OpsDataQueryPort` (querying `customer_order`, `department_ticket`, `payment`, `refund`, `reconciliation_run`), and `OrderCompletionPort` (`OrderCompletionService`).
   - Hook `TransactionCompleteHandler.onTransactionComplete` into Monisha's `PAID` transaction (confirm, webhook, offline settlement) and `SessionServiceImpl.lockActiveSessionForCheckout` into `checkout-started`.
   - Hook `PaymentInFlightGuard.guardNewOrder` and `guardOrderCancellation` into Ashwin's order placement/cancellation services, and fix `OrderService.place` (`phase-4-reference`) to write the full Sprint 1 outbox envelope so `OutboxRelay` does not dead-letter `order.placed`.
   - Add a `@KafkaListener` / Redpanda consumer calling `NotificationProjection.project(...)` on `order.placed`, `ticket.ready`, `payment.failed`, `refund.requested`, `payment.captured`, and `payment.needs_review` (requires `spring-kafka` dependency in the integrated `pom.xml`).
   - Update `GET /api/v1/customer/payments/{id}` and `POST /api/v1/customer/payments/{id}/confirm` to populate `orderViewToken` via `OrderViewTokenService` when session is `CLOSED` (`PAID`).
4. **End-to-End & Security Verification:**
   - Expand `Sprint3SecurityMatrixTest` (`T-SEC-02`) after merging teammate controllers (`/staff/orders/**`, `/staff/tickets/**`, `/staff/payments/**`, `/staff/refunds/**`, `/staff/reconciliation/**`, `/staff/stock/**`, `/staff/ai/suggestions/**`).
   - Import the updated `infra/keycloak/realm-venue-nexus.json` into Keycloak and verify `permissions` claims + MFA flows.
   - Run full PostgreSQL, Redis, Redpanda, and Razorpay test-mode end-to-end tests (`INTEGRATION.md` checklist).

---

## 5. Test Results & Skipped Tests

- **Command Executed:** `mvn -o test` inside `sprint3/phase3` with `JAVA_HOME=C:\Program Files\Java\jdk-21.0.11`
- **Outcome:** `BUILD SUCCESS`
- **Summary:** `Tests run: 176, Failures: 0, Errors: 0, Skipped: 2`
- **Skipped Tests (2):** Both tests in `com.venuenexus.session.service.SessionPostgresIntegrationTest` were skipped automatically via `@Testcontainers(disabledWithoutDocker = true)` because Docker / Testcontainers daemon is unavailable in this environment.
- **Test Profile Note:** `src/test/resources/application-test.yml` uses H2 (`MODE=PostgreSQL`) + mocked external ports/Redis where appropriate so all unit, WebMvc security/filter, JPA repository, and ArchUnit tests run offline without Docker. Live PostgreSQL Flyway, live Redis revocation, and Redpanda broker consumption are **not** exercised in this local run.

---

## 6. Known Issues & Unresolved Decisions (`OPEN_QUESTIONS.md`)

1. **Refund Approval Rules Ownership (`OPEN_QUESTIONS #1`):** `REFUND_APPROVE` permission mapping is implemented in Task 01, while refund request/approval/self-approval business rules belong to the Payment/Refund module (`Monisha`); confirm final ownership before integration.
2. **`SESSION_NOT_ACTIVE` HTTP Status (`403` vs `401`) & Paid Confirm Handoff (`OPEN_QUESTIONS #3`):**
   - Sprint 1/2 `ErrorCode.SESSION_NOT_ACTIVE` is `HttpStatus.FORBIDDEN` (`403`), preserved on Sprint 2 tests (`SessionActivityFilterAndCustomerEndpointTest` and `CommonStandInTest`).
   - Per Sprint 3 TRD `TR-3-5`/`TR-3-6` and `OPEN_QUESTIONS #3`, `SessionActivityFilter` and `OrderViewFilter` explicitly write HTTP `401` with `code = "SESSION_NOT_ACTIVE"` on disallowed paid-handoff and order-view routes (`AutoLogoutAndHandoffTest`, `OrderViewTokenAndFilterTest`). Confirm whether `ErrorCode.SESSION_NOT_ACTIVE` itself should move to `401` globally in Sprint 3.
3. **`ended_at` vs `closed_at` Column Name:** Code uses existing `customer_session.ended_at` (matching `V007` and `CustomerSession.java`) rather than adding/renaming to `closed_at`.
4. **Notification Audience Matrix (`OPEN_QUESTIONS #6`):** Implemented the hierarchy from `tasks/06_notifications_ops.md` (`order.placed`/`ticket.ready` -> `STAFF_ALL`, `payment.failed`/`payment.*needs_review` -> `ROLE:SUPERVISOR`, `refund.requested` -> `ROLE:VENUE_MANAGER`, visible to higher roles). Confirm if any role adjustments are needed.
5. **UI Copy Beyond Backend APIs (`OPEN_QUESTIONS #8`):** "Mark all read" and dashboard trend text have no Sprint 3 TRD endpoints and were intentionally omitted.
6. **Spring Boot Parent Version (`3.3.4` offline vs `3.5.x` target):** `sprint3/phase3/pom.xml` uses `spring-boot-starter-parent:3.3.4` because `3.5.16` parent POM could not be resolved offline against `central`; bump to `3.5.x` during online TL merge.
7. **Live Ops Venue Timezone (`OPEN_QUESTIONS #7`):** `OpsLiveService` uses `location.timezone` from `LocationDirectoryPort` and falls back to `Asia/Kolkata` when blank/invalid; note `V1` sets PostgreSQL `location.timezone DEFAULT 'UTC'` on existing rows unless overridden per venue.
