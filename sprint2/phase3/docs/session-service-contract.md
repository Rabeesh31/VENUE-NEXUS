# Session Service Contract (Sprint 2 Phase 3)

**Owner:** Steffina (Phase 3)
**Package:** `com.venuenexus.session.api`

This document defines the frozen public contract for `SessionService` so Phase 4 (Order/Cart/Venue), Phase 5 (OTP/QR), and Sprint 3 (Payment) can code against it cleanly.

---

## 1. Public Java Interface (`com.venuenexus.session.api.SessionService`)

```java
public interface SessionService {
    PendingSession createPending(CreatePendingCommand cmd);
    SessionView confirm(UUID tenantId, UUID sessionId, StaffActor actor);
    SessionView reject(UUID tenantId, UUID sessionId, StaffActor actor, RejectReason reason);
    SessionView endManual(UUID tenantId, UUID sessionId);
    SessionView endAfterPayment(UUID tenantId, UUID sessionId); // NOT exposed over HTTP
    int revokeByResource(UUID tenantId, UUID resourceId);       // called when a QR is revoked
}
```

###Supporting Types (`com.venuenexus.session.api`)
- `CreatePendingCommand(UUID tenantId, UUID venueId, UUID resourceId, String mobileHash, String maskedMobile)`
- `PendingSession(UUID sessionId, String credential, Instant expiresAt)`
- `StaffActor(UUID userId, UUID tenantId, Set<UUID> venueIds, Set<String> roles)`
- `SessionView(UUID sessionId, UUID tenantId, UUID venueId, UUID resourceId, String maskedMobile, SessionState state, EndReason endReason, UUID confirmedBy, Instant createdAt, Instant activatedAt, Instant lastActivityAt, Instant expiresAt, Instant endedAt)`
- `RejectReason`: `WRONG_TABLE`, `NOT_PRESENT`, `OTHER`

---

## 2. Frozen States & End Reasons

### `SessionState`
- `PENDING_STAFF_CONFIRMATION`
- `ACTIVE`
- `CLOSED`

*(No `PENDING_OTP`, `ENDED_MANUAL`, `ENDED_PAID`, or `EXPIRED` states exist.)*

### `EndReason` (only set when `state == CLOSED`)
- `MANUAL`
- `PAID`
- `IDLE`
- `REJECTED`
- `REVOKED`

### `EndReasonMapping`
| Trigger / Cause | Resulting `EndReason` |
|---|---|
| Customer or staff manual end (`endManual`) | `MANUAL` |
| Payment settlement (`endAfterPayment`) | `PAID` |
| Inactivity idle timeout (> 15 min) | `IDLE` |
| Absolute session expiry (6 hours) | `IDLE` |
| Staff rejection (`reject`) | `REJECTED` |
| Pending confirmation timeout (> 10 min) | `REVOKED` |
| QR revocation (`revokeByResource`) | `REVOKED` |

---

## 3. Allowed Transition Table (`SessionTransitions`)

| From State | To State | Trigger | Allowed `EndReason` |
|---|---|---|---|
| *(new)* | `PENDING_STAFF_CONFIRMATION` | `createPending` | `null` |
| `PENDING_STAFF_CONFIRMATION` | `ACTIVE` | `confirm` | `null` |
| `PENDING_STAFF_CONFIRMATION` | `CLOSED` | `reject` / `revoke` / `endManual` | `REJECTED`, `REVOKED`, `MANUAL` |
| `ACTIVE` | `CLOSED` | `endManual` / `expire` / `endAfterPayment` / `revoke` | `MANUAL`, `IDLE`, `PAID`, `REVOKED` |
| `CLOSED` | *(any)* | *(any)* | **Forbidden** -> `INVALID_TRANSITION` (`409`) |

Every transition:
1. Is executed only by `SessionService` (enforced by ArchUnit).
2. Uses optimistic locking (`@Version`) on `customer_session`.
3. Writes an `audit_log` entry via `AuditPort` and an `outbox_event` entry (`session.pending`, `session.activated`, `session.ended`) via `OutboxPort` in the **same database transaction**.
4. Increments Micrometer counter `session_state_total{state="<STATE>"}`.
5. On transition to `CLOSED`, adds `sessionId` to the Redis revocation set with TTL equal to remaining credential lifetime.

---

## 4. Error Codes & HTTP Statuses

| Error Code | HTTP Status | Meaning |
|---|---|---|
| `SESSION_NOT_ACTIVE` | `403` | Credential is valid but session is not `ACTIVE` (e.g. still pending, or closed/revoked on restricted routes) |
| `SESSION_EXPIRED` | `401` | Credential expired, or session failed idle/absolute timeout |
| `INVALID_TRANSITION` | `409` | Transition not permitted from current state (e.g., confirming a closed session, optimistic lock conflict, or non-zero balance on `endAfterPayment`) |
| `ACTIVE_SESSION_EXISTS` | `409` | Number already has an open (`PENDING_STAFF_CONFIRMATION` or `ACTIVE`) session at this venue |
| `RESOURCE_OUT_OF_SERVICE` | `409` | Target table/resource status is `OUT_OF_SERVICE` |
| `RESOURCE_NOT_FOUND` | `404` | Session or resource does not exist for the authenticated tenant |

---

## 5. Redis Key Naming (`RedisKeys`, via Spring Data Redis)

- `vn:session:revoked:{sessionId}` — revocation marker; TTL = remaining credential lifetime.
- `vn:session:activity:{sessionId}` — activity throttle marker (`SET NX EX 30`).

---

## 6. Outbox Event Types

- `session.pending` — emitted on `createPending` (`sessionId`, `tenantId`, `venueId`, `resourceId`, `maskedMobile`, `state`)
- `session.activated` — emitted on `confirm` (`sessionId`, `tenantId`, `venueId`, `resourceId`, `confirmedBy`, `state`)
- `session.ended` — emitted on transition to `CLOSED` (`sessionId`, `tenantId`, `venueId`, `resourceId`, `previousState`, `endReason`, `state`)

*(Payloads never contain full mobile numbers, credentials, or tokens.)*
