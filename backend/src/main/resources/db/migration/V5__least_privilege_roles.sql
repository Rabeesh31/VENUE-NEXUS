-- Provision non-login roles for deployments that separate migration and
-- runtime identities. Credentials and LOGIN grants remain deployment-managed.
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'venue_nexus_app') THEN
        CREATE ROLE venue_nexus_app NOLOGIN;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'venue_nexus_readonly') THEN
        CREATE ROLE venue_nexus_readonly NOLOGIN;
    END IF;
END
$$;

REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO venue_nexus_app, venue_nexus_readonly;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO venue_nexus_app;
GRANT SELECT ON ALL TABLES IN SCHEMA public TO venue_nexus_readonly;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO venue_nexus_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO venue_nexus_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT SELECT ON TABLES TO venue_nexus_readonly;
