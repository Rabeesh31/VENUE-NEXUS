# Flyway migrations are append-only. Preserve the released V1–V5 history.
# Naming convention: V<version>__<description>.sql.
# V6__otp_challenge.sql adds OTP challenge persistence.
# V7__customer_session.sql adds customer session persistence.
# V8__menu_item_catalogue.sql adds the Phase 4 tenant/venue-scoped menu catalogue.
# V021__row_level_security.sql adds Sprint 4 forced RLS, roles (venue_nexus_app, venue_nexus_flyway, venue_nexus_relay, venue_nexus_backup), and public SECURITY DEFINER lookups.
# V022__resource_types_and_stays.sql adds resource_type_config, stay, ROOM constraint, assignment_rule, and customer_session stay columns.
# V023__service_catalog_and_requests.sql adds request_type, service_request, request_history, staff_availability, and stay_charge.
# V024__automation_rules_and_runs.sql adds automation_rule and automation_run.
# V025__daily_metrics_and_feedback.sql adds daily_metric, metric_event_applied, and feedback.
# V026__retention_setting.sql adds retention_setting (always applied).
