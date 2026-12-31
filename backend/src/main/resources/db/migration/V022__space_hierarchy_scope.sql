-- ============================================================================
-- Flyway V020: enforce tenant/location scope for nested spaces.
-- V019 remains untouched because it may already exist in applied histories.
-- ============================================================================

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM space child
        LEFT JOIN space parent
          ON parent.id = child.parent_space_id
         AND parent.tenant_id = child.tenant_id
         AND parent.location_id = child.location_id
        WHERE child.parent_space_id IS NOT NULL
          AND parent.id IS NULL
    ) THEN
        RAISE EXCEPTION 'V020 preflight failed: nested space parent belongs to another tenant or location; inspect space.parent_space_id before retrying';
    END IF;
END $$;

-- Replace the single-column FK with an equivalent cascading FK that also
-- enforces tenant/location consistency, including under concurrent writes.
ALTER TABLE space DROP CONSTRAINT IF EXISTS space_parent_space_id_fkey;
ALTER TABLE space
    ADD CONSTRAINT fk_space_tenant_location_parent
    FOREIGN KEY (tenant_id, location_id, parent_space_id)
    REFERENCES space (tenant_id, location_id, id)
    ON DELETE CASCADE;
