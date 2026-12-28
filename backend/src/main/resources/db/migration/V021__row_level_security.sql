-- ============================================================================
-- Flyway Migration V021: Sprint 4 Row-Level Security & Database Roles
-- Implements TRD §3.5 and TR-4-15:
--   1. Hardens application runtime role (venue_nexus_app: non-superuser, non-owner, NOBYPASSRLS)
--   2. Creates separate BYPASSRLS roles for Flyway, Outbox Relay, and Backups
--   3. Enables + FORCEs RLS and creates tenant_isolation policy on every
--      tenant-scoped table from V1 through V020
--   4. Provides narrow SECURITY DEFINER tenant lookup functions for public
--      unauthenticated routes (QR resolve, OTP, session, payment webhook)
--
-- Non-tenant tables explicitly excluded from RLS (no tenant_id column):
--   - tenant                 (top-level tenant registry; parent of all tenant_id FKs)
--   - refresh_token          (scoped via user_id -> app_user)
--   - resource_qr            (scoped via resource_id -> resource; looked up by public QR token hash)
--   - audit_chain            (per-tenant/platform sequence lock table keyed by chain_key)
--   - idempotency_record     (scoped by (idempotency_key, scope))
--   - webhook_event          (global payment-provider webhook deduplication table)
--   - flyway_schema_history  (Flyway internal migration metadata table)
-- ============================================================================

-- 1. Roles: non-login roles so credentials/LOGIN grants stay deployment-managed
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'venue_nexus_app') THEN
        CREATE ROLE venue_nexus_app NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
    ELSE
        ALTER ROLE venue_nexus_app NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'venue_nexus_readonly') THEN
        CREATE ROLE venue_nexus_readonly NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
    ELSE
        ALTER ROLE venue_nexus_readonly NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'venue_nexus_flyway') THEN
        CREATE ROLE venue_nexus_flyway NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE BYPASSRLS;
    ELSE
        ALTER ROLE venue_nexus_flyway BYPASSRLS;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'venue_nexus_relay') THEN
        CREATE ROLE venue_nexus_relay NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE BYPASSRLS;
    ELSE
        ALTER ROLE venue_nexus_relay BYPASSRLS;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'venue_nexus_backup') THEN
        CREATE ROLE venue_nexus_backup NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE BYPASSRLS;
    ELSE
        ALTER ROLE venue_nexus_backup BYPASSRLS;
    END IF;
END
$$;

-- Schema and table privileges
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO venue_nexus_app, venue_nexus_readonly, venue_nexus_relay, venue_nexus_backup;
GRANT ALL ON SCHEMA public TO venue_nexus_flyway;

GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO venue_nexus_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO venue_nexus_app;

GRANT SELECT ON ALL TABLES IN SCHEMA public TO venue_nexus_readonly, venue_nexus_backup;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO venue_nexus_backup;

GRANT SELECT, INSERT, UPDATE ON ALL TABLES IN SCHEMA public TO venue_nexus_relay;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO venue_nexus_relay;

GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO venue_nexus_flyway;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO venue_nexus_flyway;

ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO venue_nexus_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT SELECT ON TABLES TO venue_nexus_readonly, venue_nexus_backup;
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE ON TABLES TO venue_nexus_relay;

-- 2. Enable and FORCE Row-Level Security on every tenant-scoped table (V1–V020)
DO $$
DECLARE
    tbl TEXT;
    tenant_tables TEXT[] := ARRAY[
        'organisation',
        'location',
        'space',
        'department',
        'app_user',
        'resource',
        'audit_log',
        'outbox_event',
        'qr_credential',
        'otp_challenge',
        'customer_session',
        'menu_item',
        'server_side_cart',
        'cart_item',
        'customer_order',
        'order_item',
        'order_status_history',
        'department_ticket',
        'ticket_item',
        'staff_department',
        'payment',
        'payment_order_link',
        'refund',
        'receipt_counter',
        'receipt',
        'reconciliation_run',
        'notification',
        'notification_read',
        'location_setting',
        'feature_flag',
        'ai_suggestion',
        'stock_level',
        'order_stock_reservation'
    ];
BEGIN
    FOREACH tbl IN ARRAY tenant_tables LOOP
        IF to_regclass(format('public.%I', tbl)) IS NOT NULL THEN
            EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', tbl);
            EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', tbl);
            EXECUTE format('DROP POLICY IF EXISTS tenant_isolation ON %I', tbl);
            EXECUTE format(
                'CREATE POLICY tenant_isolation ON %I ' ||
                'USING (tenant_id = NULLIF(current_setting(''app.tenant_id'', true), '''')::uuid ' ||
                'OR NULLIF(current_setting(''app.role'', true), '''') = ''PLATFORM'') ' ||
                'WITH CHECK (tenant_id = NULLIF(current_setting(''app.tenant_id'', true), '''')::uuid ' ||
                'OR NULLIF(current_setting(''app.role'', true), '''') = ''PLATFORM'')',
                tbl
            );
        END IF;
    END LOOP;
END
$$;

-- 3. Narrow SECURITY DEFINER lookups for public unauthenticated routes
-- Return only tenant_id (UUID) before application sets transaction-local app.tenant_id.
-- No PII, mobile numbers, hashes, or secrets are exposed.

CREATE OR REPLACE FUNCTION lookup_tenant_by_qr_token_hash(p_token_hash VARCHAR)
RETURNS UUID
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
    SELECT r.tenant_id
    FROM resource_qr qr
    JOIN resource r ON r.id = qr.resource_id
    WHERE qr.token_hash = p_token_hash
      AND qr.status = 'ACTIVE'
    LIMIT 1;
$$;

CREATE OR REPLACE FUNCTION lookup_tenant_by_resource_id(p_resource_id UUID)
RETURNS UUID
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
    SELECT r.tenant_id
    FROM resource r
    WHERE r.id = p_resource_id
    LIMIT 1;
$$;

CREATE OR REPLACE FUNCTION lookup_tenant_by_otp_challenge_id(p_challenge_id UUID)
RETURNS UUID
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
    SELECT o.tenant_id
    FROM otp_challenge o
    WHERE o.id = p_challenge_id
    LIMIT 1;
$$;

CREATE OR REPLACE FUNCTION lookup_tenant_by_session_id(p_session_id UUID)
RETURNS UUID
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
    SELECT s.tenant_id
    FROM customer_session s
    WHERE s.id = p_session_id
    LIMIT 1;
$$;

CREATE OR REPLACE FUNCTION lookup_tenant_by_payment_provider_order(p_provider VARCHAR, p_provider_order_id VARCHAR)
RETURNS UUID
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_tenant_id UUID;
BEGIN
    IF to_regclass('public.payment') IS NULL THEN
        RETURN NULL;
    END IF;
    EXECUTE 'SELECT tenant_id FROM payment WHERE provider = $1 AND provider_order_id = $2 LIMIT 1'
        INTO v_tenant_id
        USING p_provider, p_provider_order_id;
    RETURN v_tenant_id;
END;
$$;

REVOKE ALL ON FUNCTION lookup_tenant_by_qr_token_hash(VARCHAR) FROM PUBLIC;
REVOKE ALL ON FUNCTION lookup_tenant_by_resource_id(UUID) FROM PUBLIC;
REVOKE ALL ON FUNCTION lookup_tenant_by_otp_challenge_id(UUID) FROM PUBLIC;
REVOKE ALL ON FUNCTION lookup_tenant_by_session_id(UUID) FROM PUBLIC;
REVOKE ALL ON FUNCTION lookup_tenant_by_payment_provider_order(VARCHAR, VARCHAR) FROM PUBLIC;

GRANT EXECUTE ON FUNCTION lookup_tenant_by_qr_token_hash(VARCHAR) TO venue_nexus_app;
GRANT EXECUTE ON FUNCTION lookup_tenant_by_resource_id(UUID) TO venue_nexus_app;
GRANT EXECUTE ON FUNCTION lookup_tenant_by_otp_challenge_id(UUID) TO venue_nexus_app;
GRANT EXECUTE ON FUNCTION lookup_tenant_by_session_id(UUID) TO venue_nexus_app;
GRANT EXECUTE ON FUNCTION lookup_tenant_by_payment_provider_order(VARCHAR, VARCHAR) TO venue_nexus_app;
