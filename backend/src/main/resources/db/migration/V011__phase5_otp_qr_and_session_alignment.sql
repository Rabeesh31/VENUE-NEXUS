-- ============================================================================
-- Flyway Migration V011: Phase 5 OTP-to-QR link and masked mobile on session
-- Preserves V1-V10 untouched and preserves the 7-state session model in V007.
-- ============================================================================

-- 1. Link OTP challenges to the QR credential that initiated them
ALTER TABLE otp_challenge
    ADD COLUMN qr_credential_id UUID REFERENCES qr_credential(id) ON DELETE SET NULL;

CREATE INDEX idx_otp_challenge_qr_credential
    ON otp_challenge (tenant_id, qr_credential_id);

-- 2. Store display-safe masked mobile on customer_session for staff queues
ALTER TABLE customer_session
    ADD COLUMN mobile_masked VARCHAR(24);
