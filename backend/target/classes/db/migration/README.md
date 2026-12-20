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
| V011 | `V011__order_workflow_and_tickets.sql` | Sprint 3 | `order_status_history`, `department_ticket`, `ticket_item`, `staff_department`; extends `customer_order` |
| V012 | `V012__payment_and_webhook.sql` | Sprint 3 | `payment`, `payment_order_link`, `webhook_event` |
| V013 | `V013__refund_and_receipt.sql` | Sprint 3 | `refund`, `receipt_counter`, `receipt` |
| V014 | `V014__reconciliation_and_notifications.sql` | Sprint 3 | `reconciliation_run`, `notification`, `notification_read` |
| V015 | `V015__settings_feature_flags_and_ai_log.sql` | Sprint 3 | `location_setting`, `feature_flag`, `ai_suggestion` |
| V016 | `V016__stock_level.sql` | Sprint 3 | `stock_level` |
| V017 | `V017__location_code.sql` | Sprint 1 schema follow-up | adds nullable `location.location_code` |
| V018 | `V018__sprint3_data_integrity.sql` | Sprint 3 remediation | normalizes order status and enforces tenant/location relationship integrity |
| V019 | `V019__space_hierarchy_scope.sql` | Sprint 3 remediation | adds a tenant/location-scoped self-FK for nested spaces |

## Rules
1. Never edit or delete an already committed migration file.
2. Add new schema changes using the next sequential Flyway version (currently V020 or higher); never overwrite an existing migration.
3. Demo seed data lives in `backend/src/main/resources/db/seed/demo-catalogue-seed.json` (and is never mixed into production Flyway schema migrations).
4. V018 is a new forward-only migration. It maps existing `IN_PREPARATION` orders and history entries to `PREPARING`; it never edits V011 or earlier migrations. Composite constraints validate existing data during migration. If validation fails, Flyway rolls back the migration; inspect and resolve the reported inconsistent rows explicitly before retrying. Do not delete or silently reassign those rows.
5. V019 replaces the single-column nested-space foreign key with a composite tenant/location-scoped foreign key, preserving cascading deletes. It aborts if existing parent-space relationships cross a tenant or location.

## Database setup and verification

The application runs Flyway at startup using the configured datasource. From the repository root in PowerShell:

```powershell
mvn -f .\backend\pom.xml spring-boot:run
```

Clean-database migration, incremental Sprint 2-to-Sprint 3 upgrade, Hibernate schema validation, and the Sprint 3 repository/constraint tests are covered by the backend integration tests:

```powershell
mvn -f .\backend\pom.xml "-Dtest=FlywayMigrationIntegrationTest,Sprint3EntitiesRepositoriesAndSeedIntegrationTest,Sprint3ConstraintsAndOptimisticLockingIntegrationTest" test
```

Before applying V018/V019 to an existing staging database, run the read-only relationship preflight from the repository root:

```powershell
psql -v ON_ERROR_STOP=1 -d $env:PGDATABASE -f .\docs\db-sprint3-integrity-preflight.sql
```

Configure the normal PostgreSQL connection variables (`PGHOST`, `PGPORT`, `PGDATABASE`, and `PGUSER`) for the staging database without placing credentials in source control or command history. The query returns rows that need investigation; `IN_PREPARATION` order/history rows are expected normalization candidates, while other rows indicate relationships that must be resolved explicitly. The script does not change data. Take the normal database backup/snapshot and follow the deployment procedure after reviewing its output. V018 and V019 also perform transactional checks when they run and abort rather than deleting or reassigning inconsistent rows.

## Sprint 3 demo seed

`DemoSprint3SeedRunner` is an `ApplicationRunner` active only for `local` and `dev`. It calls `DemoSprint3SeedService.seedIfMissing()` after application startup. `application-local.yml` enables it by default via `DEMO_SPRINT3_SEED_ENABLED`; the base application configuration defaults it off.

```powershell
$env:DEMO_SPRINT3_SEED_ENABLED = "true"
mvn -f .\backend\pom.xml spring-boot:run "-Dspring-boot.run.profiles=local"
```

The seed service loads `db/seed/demo-sprint3-seed.json`, ensures departments, three staff-department assignments, one location setting and disabled AI flags for each demo tenant, and preserves existing records on reruns. This is separate from Flyway and is not run in the default profile.
