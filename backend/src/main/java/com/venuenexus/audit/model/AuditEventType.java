package com.venuenexus.audit.model;

/**
 * Standard audit event types.
 * Matches docs/security.md §6.3 and Step 1.4.
 */
public enum AuditEventType {

    // --- Active Sprint 1 Events ---
    AUTH_LOGIN(true, "Staff user authenticated successfully."),
    QR_REVOKED(true, "QR identity revoked for a resource."),
    AUTH_LOGIN_FAILED(true, "Failed staff authentication attempt."),
    AUTH_LOGOUT(true, "Staff user signed out."),
    AUTH_REFRESH(true, "Staff refresh token rotated."),
    AUTH_REFRESH_REUSE_DETECTED(true, "Revoked refresh token presented; security breach mitigated."),
    USER_CREATED(true, "Staff user account created."),
    TENANT_CREATED(true, "New tenant provisioned."),
    QR_ISSUED(true, "QR identity issued for a resource."),
    QR_REISSUED(true, "QR identity revoked and reissued atomically."),
    OTP_REQUESTED(false, "Customer requested an SMS verification code."),
    OTP_DELIVERY_FAILED(false, "SMS verification code delivery failed."),
    OTP_EXPIRED(false, "Customer verification code expired."),
    OTP_LOCKED(false, "Customer verification code challenge was locked."),
    OTP_VERIFY_FAILED(false, "Customer verification code did not match."),
    OTP_QR_REVOKED(false, "Verification was rejected because its QR credential was revoked."),
    OTP_VERIFIED(false, "Customer verification code was accepted."),
    SESSION_PENDING(false, "Verified customer session is pending staff confirmation."),
    SESSION_ACTIVATED(false, "Customer session was activated by staff."),
    SESSION_REJECTED(false, "Customer session was rejected by staff."),
    SESSION_REVOKED(false, "Customer session was revoked."),
    SESSION_EXPIRED(false, "Customer session expired."),
    SESSION_PENDING_TIMEOUT(false, "Pending customer session expired before confirmation."),

    // --- Reserved Events (CR-02, CR-03, CR-04/05 for Sprints 2-4) ---
    PAYMENT_SUCCEEDED(false, "Payment transaction captured successfully."),
    REFUND_REQUESTED(false, "Refund request initiated."),
    SESSION_ENDED(false, "Customer session closed."),
    AI_FEATURE_USED(false, "AI recommendation or chatbot feature invoked."),
    ORDER_ACCEPTED(false, "Order accepted by staff."),
    ORDER_REJECTED(false, "Order rejected by staff."),
    ORDER_CANCELLED(false, "Order cancelled by customer or staff."),
    ORDER_STATUS_CHANGED(false, "Order status changed."),
    PAYMENT_CREATED(false, "Payment created for an outstanding session balance."),
    PAYMENT_FAILED(false, "Payment verification or provider processing failed."),
    PAYMENT_CANCELLED(false, "Payment cancelled."),
    OFFLINE_SETTLEMENT(false, "Session balance settled offline by staff."),
    REFUND_APPROVED(false, "Refund request approved."),
    REFUND_REJECTED(false, "Refund request rejected."),
    REFUND_COMPLETED(false, "Refund completed."),
    REFUND_FAILED(false, "Refund processing failed."),
    RECEIPT_RESENT(false, "Receipt link resent by staff."),
    SESSION_CLOSED_AUTO(false, "Session closed automatically after settlement."),
    RECOVERY_ACTION(false, "Supervisor recovery action performed."),
    AI_FLAG_CHANGED(false, "AI feature flag changed."),
    AI_SUGGESTION_RESPONDED(false, "Staff accepted or dismissed an AI suggestion."),
    SETTINGS_CHANGED(false, "Location settings changed.");

    private final boolean activeInSprint1;
    private final String description;

    AuditEventType(boolean activeInSprint1, String description) {
        this.activeInSprint1 = activeInSprint1;
        this.description = description;
    }

    public boolean isActiveInSprint1() {
        return activeInSprint1;
    }

    public String getDescription() {
        return description;
    }
}
