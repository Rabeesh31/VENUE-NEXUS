-- ============================================================================
-- Idempotent Hotel Demo Seed Data (Sprint 4 Phase 2)
-- Seeds: Hotel tenant, organisation, location, resource_type_config (ROOM),
--        rooms, departments (Housekeeping, Maintenance, Room service, Amenities),
--        staff_department rows, request_types (SLA 30, 60, 30, 20 min),
--        sample stays, and default retention_setting.
-- Safe to run repeatedly (ON CONFLICT DO NOTHING).
-- ============================================================================

INSERT INTO tenant (id, name, status, branding)
VALUES ('44444444-4444-4444-4444-444444444401', 'Azure Palms Hotel', 'ACTIVE', '{"vertical":"HOTEL"}')
ON CONFLICT (id) DO NOTHING;

INSERT INTO organisation (id, tenant_id, name, status)
VALUES ('44444444-4444-4444-4444-444444444402', '44444444-4444-4444-4444-444444444401', 'Azure Palms Hospitality', 'ACTIVE')
ON CONFLICT (id) DO NOTHING;

INSERT INTO location (id, tenant_id, organisation_id, name, location_code, timezone, currency, config)
VALUES ('44444444-4444-4444-4444-444444444403', '44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444402',
        'Azure Palms Resort - Goa', 'AZPGOA', 'Asia/Kolkata', 'INR', '{}')
ON CONFLICT (id) DO NOTHING;

INSERT INTO resource_type_config (tenant_id, resource_type, enabled, capabilities)
VALUES ('44444444-4444-4444-4444-444444444401', 'ROOM', TRUE, '{"orders":false,"requests":true}')
ON CONFLICT (tenant_id, resource_type) DO NOTHING;

-- Rooms
INSERT INTO resource (id, tenant_id, location_id, resource_code, display_name, resource_type, status, activation_policy, capabilities)
VALUES
  ('44444444-4444-4444-4444-444444444101', '44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444403', 'RM-101', 'Room 101', 'ROOM', 'AVAILABLE', 'INSTANT', '{"requests":true}'),
  ('44444444-4444-4444-4444-444444444102', '44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444403', 'RM-102', 'Room 102', 'ROOM', 'AVAILABLE', 'INSTANT', '{"requests":true}'),
  ('44444444-4444-4444-4444-444444444103', '44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444403', 'RM-204', 'Room 204', 'ROOM', 'AVAILABLE', 'INSTANT', '{"requests":true}')
ON CONFLICT (id) DO NOTHING;

-- Hotel Departments: Housekeeping, Maintenance, Room service, Amenities
INSERT INTO department (id, tenant_id, location_id, name, department_type)
VALUES
  ('44444444-4444-4444-4444-444444444201', '44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444403', 'Housekeeping', 'HOUSEKEEPING'),
  ('44444444-4444-4444-4444-444444444202', '44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444403', 'Maintenance', 'MAINTENANCE'),
  ('44444444-4444-4444-4444-444444444203', '44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444403', 'Room service', 'ROOM_SERVICE'),
  ('44444444-4444-4444-4444-444444444204', '44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444403', 'Amenities', 'AMENITIES')
ON CONFLICT (id) DO NOTHING;

-- Hotel Staff Users (password hash placeholder for local/dev seed only)
INSERT INTO app_user (id, tenant_id, organisation_id, location_id, department_id, email, password_hash, display_name, role, status, is_available)
VALUES
  ('44444444-4444-4444-4444-444444444301', '44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444402', '44444444-4444-4444-4444-444444444403', '44444444-4444-4444-4444-444444444201', 'reception@azurepalms.demo', '$2a$12$demoPlaceholderHashOnlyForSeedData000000000000000000', 'Reception Desk', 'SUPERVISOR', 'ACTIVE', TRUE),
  ('44444444-4444-4444-4444-444444444302', '44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444402', '44444444-4444-4444-4444-444444444403', '44444444-4444-4444-4444-444444444201', 'hk.staff@azurepalms.demo', '$2a$12$demoPlaceholderHashOnlyForSeedData000000000000000000', 'A. Kumar (Housekeeping)', 'STAFF', 'ACTIVE', TRUE),
  ('44444444-4444-4444-4444-444444444303', '44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444402', '44444444-4444-4444-4444-444444444403', '44444444-4444-4444-4444-444444444202', 'maint.staff@azurepalms.demo', '$2a$12$demoPlaceholderHashOnlyForSeedData000000000000000000', 'R. Nair (Maintenance)', 'STAFF', 'ACTIVE', TRUE)
ON CONFLICT (id) DO NOTHING;

INSERT INTO staff_department (tenant_id, user_id, department)
VALUES
  ('44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444302', 'HOUSEKEEPING'),
  ('44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444302', 'AMENITIES'),
  ('44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444303', 'MAINTENANCE'),
  ('44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444303', 'ROOM_SERVICE')
ON CONFLICT (tenant_id, user_id, department) DO NOTHING;

-- Request types with SLA 30, 60, 30, 20 minutes (S4-D-6)
INSERT INTO request_type (id, tenant_id, venue_id, code, name, department, sla_minutes, active, sort_order)
VALUES
  ('44444444-4444-4444-4444-444444444501', '44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444403', 'HOUSEKEEPING', 'Housekeeping', 'HOUSEKEEPING', 30, TRUE, 1),
  ('44444444-4444-4444-4444-444444444502', '44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444403', 'MAINTENANCE', 'Maintenance', 'MAINTENANCE', 60, TRUE, 2),
  ('44444444-4444-4444-4444-444444444503', '44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444403', 'ROOM_SERVICE', 'Room service', 'ROOM_SERVICE', 30, TRUE, 3),
  ('44444444-4444-4444-4444-444444444504', '44444444-4444-4444-4444-444444444401', '44444444-4444-4444-4444-444444444403', 'AMENITIES', 'Amenities', 'AMENITIES', 20, TRUE, 4)
ON CONFLICT (id) DO NOTHING;

-- Sample active stay
INSERT INTO stay (id, tenant_id, venue_id, resource_id, guest_name, booking_ref, stay_code_hash, check_in_at, check_out_at, status, created_by)
VALUES (
  '44444444-4444-4444-4444-444444444601',
  '44444444-4444-4444-4444-444444444401',
  '44444444-4444-4444-4444-444444444403',
  '44444444-4444-4444-4444-444444444103',
  'Ananya Sharma',
  'BK-2026-1204',
  repeat('a', 64),
  CURRENT_TIMESTAMP - INTERVAL '1 day',
  CURRENT_TIMESTAMP + INTERVAL '2 days',
  'ACTIVE',
  '44444444-4444-4444-4444-444444444301'
)
ON CONFLICT (id) DO NOTHING;

INSERT INTO retention_setting (tenant_id, otp_days, session_pii_days, feedback_days)
VALUES ('44444444-4444-4444-4444-444444444401', 7, 90, 365)
ON CONFLICT (tenant_id) DO NOTHING;
