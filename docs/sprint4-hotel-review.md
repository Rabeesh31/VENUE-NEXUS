# Sprint 4 Phase 4 review • Ashwin

The allocation on page 5 of DOC-20261227-WA0003.pdf defines Ashwin's backend scope. This review uses the Sprint 4 PRD, TRD, UI/UX specification and implementation plan. The results cover local integration. Shared release acceptance is pending.

| Allocation and references | Implementation and local evidence | Remaining verification |
| --- | --- | --- |
| 4.1 • FR-4-09, BR-S4-02, TR-4-7, task 13.6 | Reception can search eligible rooms, create and list stays, inspect requests and end a stay. Stay expiry and manual close cancel open work, preserve completed work and call the session bridge. T-HTL-01, 03, 08 cap and 11 exercise these paths. | The integrated verification service exercises T-HTL-02, 08, 09 and 10 locally. Confirm gateway rate limiting against deployed Kong. |
| 4.2 • FR-4-08, FR-4-10, task 13.7 | ROOM capabilities, catalogue CRUD for the specified GET/POST/PUT operations, active filtering and disabled-type rejection use V022–V023. The hotel seed includes four service types. | Verify the approved frontend contract. V023 has no description column for the optional one-line UI copy. |
| 4.3 • FR-4-10, FR-4-12, BR-S4-01, TR-4-8 | T-HTL-04–07 cover idempotent submission, invalid sessions, other-session isolation, confirmation, reopening and expiry. Guest reads omit individual assignees. Cancellation reasons distinguish checkout from guest action. | MockMvc exercises signed active and read-only tokens through the filters. Verify the external order-view issuer and Redis revocation in deployment. |
| 4.4 • FR-4-11–12, BR-S4-04, TR-4-9, task 13.8 | T-ASG-01–02 cover load balancing, rotation, manual assignment, eligibility, retries, notification and conflict handling. Staff can read duty status, work tasks and see completions by venue-local date. | Replace the test counter with live Redis. Staff availability defaults off for a missing record. The sign-in reset needs the shared authentication lifecycle. |
| 4.5 • FR-4-13, BR-S4-05, TR-4-10, task 14.1 | SLA board, details, priority, escalation metrics, late-ticket events and notification storage are implemented. T-SLA-01–03 cover both levels, retry suppression and simultaneous writers. | Phase 5 must route ESCALATE through SlaService and verify report consumption. Phase 1 supplies the relay, Redis and metrics collection. |
| 4.6 • FR-4-33–34 and task 14.7 | Group invitations and charge posting stay outside the current delivery. | The allocation requires all Must items to pass first. The team release gate has not been verified. |

## API changes for the web and mobile teams

- GET /api/v1/staff/stays/available-rooms?q=204 searches enabled ROOM resources by name or code and excludes rooms with an active stay. The result is capped at 100. The unique active-stay index still decides simultaneous reservations.
- GET /api/v1/staff/stays/{id}/requests includes completed and cancelled requests for reception, even after checkout.
- GET /api/v1/staff/requests/{id} exposes the status timeline, assignee and escalation level to supervisors and managers.
- GET /api/v1/staff/availability returns onDuty for the current staff member.
- A cancelled summary includes cancellationReason. Use STAY_ENDED to display “Cancelled: stay ended”.

The OpenAPI draft lists 31 operations including the public QR and verification endpoints. The shared team still needs to approve it. The local tests do not certify the web screens, Flutter client, production identity provider, Redis cluster, broker, end-to-end notifications or deployment.

## Phase 1 and Phase 3 integration

The local branch uses the integrated Phase 2 schema and its existing Spring Boot 4 baseline. Source files and configuration have been selectively adapted from the two handovers. The archives were based on different application versions.

- Rithik supplied the scan-context format, public QR contract, gateway limits, Redis and broker settings, and event headers. The hotel resolver checks the current active V3 resource QR on every verification. The event adapter uses the same partition key and header conventions and handles hotel topics separately.
- Steffina supplied stay-code generation, DTOs, verification and locking behavior, tenant context requirements, Keycloak decoder and realm. The hotel bridge implements creation and revocation against the actual session table. No customer phone is collected. The V7 table has no mobile_masked column. Guest display can use the fixed Room guest label.
- The deployment profile activates the hotel integration. The shared team's local authentication, other application routes, infrastructure deployment, external order-view issuance and notification consumers are outside this module. Keep the platform's full release security and deployment gates.
- Do not ship credentials or demo users. The supplied realm template has no users. Configure identity mapping in the target environment, including the tenant and venue attributes and the API audience.

## Phase 5 boundary review

Rechecked the allocation PDF (steps 4.1–4.6 and 5.2), PRD (FR-4-08 to 13, 33–34, BR-S4-01/02/04/05/06), TRD (TR-4-7 through TR-4-12 and the API contract), UI/UX (guest experience, reception, staff queue, SLA board and automation) and the implementation plan (13.6–14.3, 14.7 and 11.1).

Phase 4 provides the transactional request actions, escalation state, event identifiers, priority and resolution metrics. No Phase 5 runtime is required for these services. Phase 5 owns evaluating triggers, deduplicating automation runs, notification rules, report projections and reconciliation. Verify those consumers in the merged environment. The module exposes an internal service contract in sprint4-hotel-phase5.md. Do not add another SLA writer or an unauthenticated automation endpoint.
