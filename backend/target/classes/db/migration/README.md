# Flyway Database Migrations (VENUE NEXUS)

All schema changes are forward-only SQL migrations executed by Flyway on PostgreSQL 16.
Hibernate `ddl-auto: validate` is enforced in `application.yml`.

## Migration Inventory

| Version | File | Scope | Key Tables |
|---|---|---|---|
| V1 | `V1__tenant_and_venue_hierarchy.sql` | Sprint 1 | `tenant`, `organisation`, `location`, `space`, `department` |
| V2 | `V2__staff_identity.sql` | Sprint 1 | `app_user`, `refresh_token` |
| V3 | `V3__resource_and_qr.sql` | Sprint 1 | `resource`, `resource_qr` |
| V4 | `V4__platform_foundation.sql` | Sprint 1 | `audit_log`, `idempotency_record`, `outbox_event` |
| V005 | `V005__qr_credential.sql` | Sprint 2 | `qr_credential` |
| V006 | `V006__otp_challenge.sql` | Sprint 2 | `otp_challenge` |
| V007 | `V007__customer_session.sql` | Sprint 2 | `customer_session` |
| V008 | `V008__menu_item.sql` | Sprint 2 | `menu_item` |
| V009 | `V009__server_side_cart.sql` | Sprint 2 | `server_side_cart`, `cart_item` |
| V010 | `V010__customer_order_and_order_item.sql` | Sprint 2 | `customer_order`, `order_item` |

## Rules
1. Never edit or delete an already committed migration file (`V1`–`V4`, `V005`–`V010`).
2. Add new schema changes only as `V011__<description>.sql` or higher.
3. Demo seed data lives in `backend/src/main/resources/db/seed/demo-catalogue-seed.json` (and is never mixed into production Flyway schema migrations).
