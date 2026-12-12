package com.venuenexus.common.context;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.resource.service.QrService;
import com.venuenexus.session.context.DatabaseCustomerContextVerifier;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionState;
import com.venuenexus.session.repository.CustomerSessionRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DatabaseCustomerContextVerifierTest {

    private final CustomerSessionRepository sessions = mock(CustomerSessionRepository.class);
    private final QrService qrService = mock(QrService.class);
    private final DatabaseCustomerContextVerifier verifier = new DatabaseCustomerContextVerifier(sessions, qrService);

    @Test
    void derivesCustomerTenantFromActiveDatabaseSessionAndIgnoresTenantHeader() {
        UUID sessionId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        CustomerSession session = new CustomerSession();
        session.setId(sessionId);
        session.setTenantId(tenantId);
        session.setState(SessionState.ACTIVE);
        session.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(5));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Session-Id", sessionId.toString());
        request.addHeader("X-Tenant-Id", UUID.randomUUID().toString());
        when(sessions.findByIdAndStateAndExpiresAtAfterAndEndedAtIsNull(
                eq(sessionId), eq(SessionState.ACTIVE), any(OffsetDateTime.class))).thenReturn(Optional.of(session));

        VerifiedRequestContext context = verifier.resolveActiveSession(request);

        assertThat(context.tenantId()).isEqualTo(tenantId);
        assertThat(context.sessionId()).isEqualTo(sessionId);
        assertThat(context.isCustomer()).isTrue();
        verify(sessions).findByIdAndStateAndExpiresAtAfterAndEndedAtIsNull(
                eq(sessionId), eq(SessionState.ACTIVE), any(OffsetDateTime.class));
    }

    @Test
    void rejectsMalformedOrNonActiveSessionCredentials() {
        MockHttpServletRequest malformed = new MockHttpServletRequest();
        malformed.addHeader("X-Session-Id", "not-a-uuid");
        assertThatThrownBy(() -> verifier.resolveActiveSession(malformed))
                .isInstanceOf(ApiException.class);
        verify(sessions, never()).findByIdAndStateAndExpiresAtAfterAndEndedAtIsNull(
                any(), any(), any());

        UUID sessionId = UUID.randomUUID();
        MockHttpServletRequest inactive = new MockHttpServletRequest();
        inactive.addHeader("X-Session-Id", sessionId.toString());
        when(sessions.findByIdAndStateAndExpiresAtAfterAndEndedAtIsNull(
                eq(sessionId), eq(SessionState.ACTIVE), any(OffsetDateTime.class))).thenReturn(Optional.empty());
        assertThatThrownBy(() -> verifier.resolveActiveSession(inactive))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("invalid or inactive");
    }

    @Test
    void resolvesTenantOnlyFromValidatedQrAndIgnoresTenantHeader() {
        UUID tenantId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-QR-Token", "valid-opaque-qr-token");
        request.addHeader("X-Tenant-Id", UUID.randomUUID().toString());
        when(qrService.validate("valid-opaque-qr-token"))
                .thenReturn(Optional.of(new QrService.ValidatedQr(tenantId, resourceId)));

        VerifiedRequestContext context = verifier.resolveTenantFromVerifiedQr(request);

        assertThat(context.tenantId()).isEqualTo(tenantId);
        assertThat(context.sessionId()).isNull();
        verify(qrService).validate("valid-opaque-qr-token");
    }

    @Test
    void rejectsUnrecognizedQrToken() {
        HttpServletRequest request = new MockHttpServletRequest();
        when(qrService.validate(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> verifier.resolveTenantFromVerifiedQr(request))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("invalid or inactive");
    }
}
