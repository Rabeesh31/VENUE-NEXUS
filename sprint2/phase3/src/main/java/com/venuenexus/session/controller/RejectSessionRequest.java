package com.venuenexus.session.controller;

import com.venuenexus.session.api.RejectReason;

/**
 * Optional request body for {@code POST /api/v1/staff/sessions/{id}/reject}.
 */
public record RejectSessionRequest(RejectReason reason) {
}
