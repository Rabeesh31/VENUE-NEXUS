package com.venuenexus.security.jwt;

/**
 * Validates that a token subject still has the status, role, and scope
 * represented by an already-issued access token.
 */
@FunctionalInterface
public interface CurrentStaffTokenValidator {

    void validate(StaffTokenClaims claims);
}
