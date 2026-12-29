package com.venuenexus.session.context;

import com.venuenexus.common.context.CustomerContextVerifier;
import com.venuenexus.common.context.VerifiedRequestContext;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.resource.service.QrService;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionState;
import com.venuenexus.session.repository.CustomerSessionRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** Validates customer session and QR credentials against persisted server-side state. */
@Component
@RequiredArgsConstructor
public class DatabaseCustomerContextVerifier implements CustomerContextVerifier {

    static final String SESSION_CREDENTIAL_HEADER = "X-Session-Id";
    static final String QR_CREDENTIAL_HEADER = "X-QR-Token";

    private final CustomerSessionRepository sessions;
    private final QrService qrService;

    @Override
    @Transactional(readOnly = true)
    public VerifiedRequestContext resolveActiveSession(HttpServletRequest request) {
        String credential = request.getHeader(SESSION_CREDENTIAL_HEADER);
        UUID sessionId;
        try {
            sessionId = UUID.fromString(credential == null ? "" : credential.trim());
        } catch (IllegalArgumentException exception) {
            throw denied();
        }

        CustomerSession session = sessions.findByIdAndStateAndExpiresAtAfterAndEndedAtIsNull(
                        sessionId, SessionState.ACTIVE, OffsetDateTime.now(ZoneOffset.UTC))
                .orElseThrow(DatabaseCustomerContextVerifier::denied);
        return VerifiedRequestContext.customer(session.getTenantId(), session.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public VerifiedRequestContext resolveTenantFromVerifiedQr(HttpServletRequest request) {
        String qrToken = request.getHeader(QR_CREDENTIAL_HEADER);
        return qrService.validate(qrToken)
                .map(qr -> new VerifiedRequestContext(qr.tenantId(), null, null, null, null, null, null))
                .orElseThrow(DatabaseCustomerContextVerifier::denied);
    }

    private static ApiException denied() {
        return new ApiException(ErrorCode.AUTH_TOKEN_INVALID, "Verified customer credential is invalid or inactive");
    }
}
