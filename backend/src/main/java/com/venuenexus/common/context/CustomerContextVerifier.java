package com.venuenexus.common.context;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Server-side customer credential boundary. Implementations must validate an opaque session
 * credential against persisted active session state, and derive tenant identity from that state.
 * Tenant, role, venue, or session identifiers supplied as ordinary scope headers are not proof.
 */
public interface CustomerContextVerifier {

    VerifiedRequestContext resolveActiveSession(HttpServletRequest request);

    VerifiedRequestContext resolveTenantFromVerifiedQr(HttpServletRequest request);
}
