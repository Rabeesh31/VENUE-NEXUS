# Venue Nexus • Sprint 4 Phase 4

**Ashwin | Hotel backend handover**

The hotel package owns stays, requests, assignment, the SLA board, escalation and late tickets. The full archive includes the existing Spring backend so the team can build the module. The hotel changes are in backend/src/main/java/com/venuenexus/hotel, the matching test package, AuditEventType and CustomerSessionAuthenticationFilter. Merge the two shared files by reviewing their differences against your current branch. Keep any newer team edits.

## Integration checklist

1. Phase 2 is integrated from feature/sprint-4-database-foundation at ad092522119324e9e234955987cb12fd341caa30. Keep this checkout's V1–V017 baseline. Apply the six unchanged migrations V021–V026 through Flyway before enabling the module. Do not copy the other branch's earlier migrations over this baseline. Check the target database history before deploying. If a previous test used the handwritten schema fixture, start a new disposable database. V022 already supports GUEST_TABLE in session_kind. The old fixture has been retired.
   - V021 installs tenant policies and roles. Use a migration administrator allowed to manage the roles. Use the restricted venue_nexus_app role for the application and set tenant context inside every transaction.
   - V022–V023 add stay, catalogue, request and assignment storage. V024–V026 supply automation, reports and retention storage. The associated Phase 2 entity, repository and location settings sources are included.
   - For demos only, apply backend/src/main/resources/db/seed/demo-hotel-seed.sql after migration. It seeds Room 204, four departments, staff, service types and an example stay. Use the identity service for live credentials. Set staff on duty before demonstrating automatic assignment.
2. The hotel profile enables HotelSessionService, the Phase 3 stay-code generator, signed Phase 1 scan contexts, stay verification, the guest authentication filter and Keycloak validation on hotel staff routes. The hotel module can run independently of the restaurant order module. Keep the shared V1–V017 + V021–V026 schema. Do not install a second controller on the same QR route. The bundled resolver is for hotel rooms. When integrating with the full platform use a single shared QR resolver that emits the same v1 signed payload and active resource_qr ID.
3. Add hotel to SPRING_PROFILES_ACTIVE. Supply OTP_PEPPER (at least 32 characters), NEXUS_SCAN_CONTEXT_SIGNING_KEY (base64 of 32 or more random bytes), NEXUS_SESSION_SIGNING_KEY and ORDER_VIEW_SIGNING_KEY (distinct raw values of 32 or more bytes), KEYCLOAK_ISSUER_URI and optionally KEYCLOAK_JWK_SET_URI. Use independent secrets and keep them out of Git. Configure the existing backend datasource, JWT_STAFF_SECRET, PUBLIC_BASE_URL and Redis settings. Rithik's environment needs the additional order-view signing key and Keycloak issuer. The hotel profile does not replace the rest of the platform security stack.
4. Use the included Kong routes. Set REDPANDA_BOOTSTRAP_SERVERS and create the stays, requests and tickets topics or override nexus.events.stays-topic, requests-topic and tickets-topic. Use a single relay owner. The bundled hotel relay publishes only stay.*, request.* and ticket.late, using tenantId:aggregateId and the Phase 1 message headers. If the shared relay owns these, disable this one with HOTEL_RELAY_ENABLED=false and update the shared routing before starting it. Rithik’s supplied generic relay otherwise sends non-order traffic to sessions. Consumers must deduplicate by eventId. Redis supplies the round-robin counter and order-view revocation lookup.
   - The Keycloak export includes the API audience mapper and excludes handover users and their credentials. Provision staff with a subject matching app_user.id and the tenant_id, venue_ids and roles claims. The configured audience defaults to venue-nexus-api. The optional permissions claim can only narrow access. Mount the supplied Kong and Keycloak files in the shared stack. Consult the team before updating an existing realm.
   - Use an active resource_qr row for a ROOM with requests enabled. Demo stay data alone does not provide a usable QR or a matching new pepper. Create a fresh stay and retain its code only for the guest. Verification locks after three incorrect attempts for 15 minutes. Active hotel tokens use stay_session, isolated from restaurant credentials. Idle expiry defaults to 15 minutes, absolute expiry to 6 hours, capped by checkout. A closed session can read only with a valid unrevoked order_view credential issued by the shared handoff. The hotel module never turns a revoked credential into a new login.
5. Monisha can connect the three internal service methods listed in docs/sprint4-hotel-phase5.md. For ESCALATE, call SlaService.escalate(scope,requestId,1) inside tenant context. A false return means no level was due. Do not issue another notification. Report consumers deduplicate by eventId. Verify the final payloads with the team before release.

## Workflow

See docs/sprint4-hotel-review.md for the requirements review and updated routes. The setting nexus.request.confirm-window-minutes controls both guest actions and automatic confirmation, and defaults to 30. The setting nexus.assignment.default-rule defaults to LEAST_LOADED and is used only when the venue has no settings row. A venue-specific rule takes precedence.

Reception creates an active stay and receives the code once. The guest catalogue requires a current stay. Use a new Idempotency-Key per request and reuse it only for an identical retry. Reads are limited to the original session. Staff use the returned version on task actions and assignments to reject stale updates. Accept claims an unassigned request. Start and complete advance the assigned task. The guest can cancel NEW or ACCEPTED. Reopening within 30 minutes writes REOPENED followed by ACCEPTED. DONE auto-confirms after 30 minutes even when checkout has occurred. Ending a stay cancels all remaining open requests with SYSTEM / STAY_ENDED.

Assignment uses a Redis increment per tenant, venue and department for rotation. Least-loaded breaks ties by the oldest recorded assignment. V023 records automatic assignments as SYSTEM and manual assignments as STAFF with the acting staff ID. The reason ASSIGNED:<worker UUID> identifies the recipient for assignment tie-breaking. Guest history excludes these internal entries. The minute job retries unassigned requests, confirms completed tasks and checks for late tickets. The default late threshold is 10 minutes, configurable via nexus.ticket.late-after-minutes. Expiry defaults to 60 seconds. SLA runs every 30 seconds and escalates to the venue manager 15 minutes after the first breach. Metrics are sla_breach_total, request_open_gauge and request_resolve_seconds. In-app notifications use the existing NEEDS_REVIEW kind with unique source keys. Check role audiences in the shared notification UI.

## Event contract

Every outbox payload has eventId, eventType, tenantId, venueId, occurredAt and the aggregate ID. No guest name, stay code or guest note is included.

| Event | Additional fields |
| --- | --- |
| stay.created / stay.ended | stayId and resourceId or reason |
| request.created | requestId, requestTypeId, department, dueAt, status, priority |
| request.status_changed | requestId, requestTypeId, priority, fromStatus, status, reason, department, assignedTo, resolveSeconds on DONE, notifyRole on checkout |
| request.assigned / request.unassigned | requestId and assignedTo or notifyRole |
| request.sla_breached / request.escalated | requestId, requestTypeId, department, priority, dueAt, level, notifyRole |
| ticket.late | ticketId, orderId, department |

## Reproduce verification

Use Java 21 and PostgreSQL 16. Use a private test cluster with disposable databases. The test account must be able to create roles, run Flyway and switch to venue_nexus_app. Set PGUSER and PGPASSWORD in the process environment. Supply VN_PHASE2_TEST_URL, VN_HOTEL_TEST_URL and VN_LIVE_TEST_URL as JDBC URLs to three empty disposable test databases. Both suites apply the real Flyway migrations. The Phase 2 suite loads demo data. Run from the full package root in PowerShell.

    .\mvnw.cmd -f backend/pom.xml test "-Dtest=HotelPostgresTest,Sprint4FlywayAndRlsIntegrationTest,LiveStayIntegrationTest,StayCodeServiceTest"

For full regression, provide VN_ORDER_TEST_URL pointing to a local disposable PostgreSQL database named phase4_test and run the command without the test selector. The audit and resource Testcontainers suites use Docker. See TEST-RESULTS.md for local substitutions.

HotelPostgresTest rolls back data after each case. It covers duplicate stays, session cap, expiry, manual checkout, all request states, idempotency, cross-session isolation, guest and staff MVC, read-only mode, task actions, assignment rules, retry, stale versions, both escalations and late-event deduplication. Session issuance and revocation, authenticated callers, audit and Redis increment use test doubles. Hotel workflows switch to venue_nexus_app with transaction-local tenant scope. Phase 2 checks forced RLS, isolation, rejected cross-tenant writes, pool reuse, seed replay and optimistic locking. The enabled Spring integration test uses the real audit store and outbox with mocked authentication and session adapters.

T-HTL-02 is an additional Python integration test in docs/sprint4-hotel-verify.py. It requires the local gateway and real Phase 3 public verification endpoint. Use a fresh disposable stay with no previous failed attempts. Set HOTEL_TEST_ORIGIN, HOTEL_TEST_CODE, HOTEL_TEST_SCANS (JSON array of five fresh scan contexts for that room) and DISPOSABLE_HOTEL_TEST=yes. Run the script with Python 3. It intentionally leaves that test stay locked. Never use real guest data.

Pending deployment checks include real Keycloak sign-in/MFA, live Redis, Kong limits, broker acknowledgements, external order-view issuance, automation consumers, mobile UI and multi-instance scheduling. Group invitations and charge posting remain optional under the Sprint 4 Must gate.

LiveStayIntegrationTest uses real HTTP filters in MockMvc, PostgreSQL, code generation, session signing, revocation, expiry and competing database transactions. The Keycloak decoder and Redis are test doubles. Kafka delivery tests use MockProducer. The shared containers were not run.
