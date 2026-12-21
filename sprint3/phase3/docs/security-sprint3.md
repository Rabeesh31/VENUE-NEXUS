# Security Notes — Sprint 3 Phase 3 Additions (Step 3.1 – 3.6)

- **Roles & MFA (unchanged):** `PLATFORM_ADMIN`, `TENANT_ADMIN`, `VENUE_MANAGER` require conditional TOTP MFA (`CONFIGURE_TOTP`) in `infra/keycloak/realm-venue-nexus.json`.
- **Sprint 3 Permissions (TR-3-14):** `ORDER_MANAGE`, `TICKET_WORK`, `PAYMENT_VIEW`, `PAYMENT_SETTLE_OFFLINE`, `REFUND_REQUEST`, `REFUND_APPROVE`, `OPS_RECOVER`, `OPS_VIEW`, `SETTINGS_MANAGE`, `AI_ADMIN`, `STOCK_MANAGE` mapped via composite client roles (`venue-nexus-api` -> `permissions` claim) and enforced in `RolePermissionMatrix` + `KeycloakJwtAuthenticationConverter`.
- **Sprint 3 Audit Event Types:** `SESSION_CLOSED_AUTO`, `RECOVERY_ACTION`, `AI_FLAG_CHANGED`, `SETTINGS_CHANGED`.
- **Sprint 3 Outbox Events:** `session.paid_closed`.
- **Order-View Credential (`typ=order_view`):** Signed with `ORDER_VIEW_SIGNING_KEY` (HS256, 120m from `ended_at`), `jti=<sid>:ov`, read-only on `GET /customer/orders`, `GET /customer/orders/{id}`, `GET /customer/receipts`, `GET /customer/receipts/{id}`. Fail-closed if Redis revocation state cannot be verified.
