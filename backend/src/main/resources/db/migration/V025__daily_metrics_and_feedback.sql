-- ============================================================================
-- Flyway Migration V025: Sprint 4 Daily Metrics, Event Deduplication & Feedback
-- Implements TRD §3.4 and Step 2.4 (numbered V025 after V020)
-- Creates: daily_metric, metric_event_applied, feedback
-- Enables forced RLS, tenant_isolation policies, and least-privilege grants.
-- ============================================================================

-- 1. Table: daily_metric
CREATE TABLE daily_metric (
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    day DATE NOT NULL,
    metric VARCHAR(40) NOT NULL,
    value BIGINT NOT NULL,
    PRIMARY KEY (tenant_id, venue_id, day, metric),
    CONSTRAINT fk_daily_metric_tenant_venue FOREIGN KEY (tenant_id, venue_id)
        REFERENCES location (tenant_id, id) ON DELETE CASCADE
);

-- 2. Table: metric_event_applied
-- Guarantees idempotent daily_metric projection updates per source_event_id
CREATE TABLE metric_event_applied (
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    source_event_id VARCHAR(80) NOT NULL,
    event_type VARCHAR(60) NOT NULL,
    applied_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, source_event_id)
);

-- 3. Table: feedback (could-have)
CREATE TABLE feedback (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    session_id UUID NOT NULL REFERENCES customer_session(id) ON DELETE CASCADE,
    rating SMALLINT NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment VARCHAR(300),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_feedback_session UNIQUE (session_id),
    CONSTRAINT fk_feedback_tenant_venue FOREIGN KEY (tenant_id, venue_id)
        REFERENCES location (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_feedback_tenant_venue_session FOREIGN KEY (tenant_id, venue_id, session_id)
        REFERENCES customer_session (tenant_id, venue_id, id) ON DELETE CASCADE
);

CREATE INDEX idx_feedback_tenant_venue_created
    ON feedback (tenant_id, venue_id, created_at DESC);

-- 4. Row-level security & grants
DO $$
DECLARE
    tbl TEXT;
BEGIN
    FOREACH tbl IN ARRAY ARRAY['daily_metric', 'metric_event_applied', 'feedback'] LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', tbl);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', tbl);
        EXECUTE format(
            'CREATE POLICY tenant_isolation ON %I ' ||
            'USING (tenant_id = NULLIF(current_setting(''app.tenant_id'', true), '''')::uuid ' ||
            'OR NULLIF(current_setting(''app.role'', true), '''') = ''PLATFORM'') ' ||
            'WITH CHECK (tenant_id = NULLIF(current_setting(''app.tenant_id'', true), '''')::uuid ' ||
            'OR NULLIF(current_setting(''app.role'', true), '''') = ''PLATFORM'')',
            tbl
        );
    END LOOP;
END
$$;

GRANT SELECT, INSERT, UPDATE, DELETE ON daily_metric, metric_event_applied, feedback TO venue_nexus_app;
GRANT SELECT ON daily_metric, metric_event_applied, feedback TO venue_nexus_readonly, venue_nexus_backup;
GRANT SELECT, INSERT, UPDATE ON daily_metric, metric_event_applied, feedback TO venue_nexus_relay;
