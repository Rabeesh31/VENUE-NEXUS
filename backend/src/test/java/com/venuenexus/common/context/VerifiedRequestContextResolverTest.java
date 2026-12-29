package com.venuenexus.common.context;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.security.StaffRole;
import com.venuenexus.security.context.CurrentStaff;
import com.venuenexus.security.context.ScopeContext;
import com.venuenexus.security.context.VerifiedRequestContextResolver;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class VerifiedRequestContextResolverTest {

    @SuppressWarnings("unchecked")
    private final ObjectProvider<CustomerContextVerifier> verifierProvider =
            (ObjectProvider<CustomerContextVerifier>) mock(ObjectProvider.class);
    private final VerifiedRequestContextResolver resolver = new VerifiedRequestContextResolver(verifierProvider);

    @AfterEach
    void clearSecurityContexts() {
        CurrentStaff.clear();
        ScopeContext.clear();
    }

    @Test
    void staffScopeComesFromVerifiedJwtContextsAndIgnoresSpoofedHeaders() {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID organisationId = UUID.randomUUID();
        UUID locationId = UUID.randomUUID();
        UUID departmentId = UUID.randomUUID();
        CurrentStaff.set(new CurrentStaff(userId, StaffRole.STAFF, tenantId,
                organisationId, locationId, departmentId, "verified-jti"));
        ScopeContext.set(new ScopeContext(StaffRole.STAFF, tenantId,
                organisationId, locationId, departmentId));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Tenant-Id", UUID.randomUUID().toString());
        request.addHeader("X-Actor-Id", UUID.randomUUID().toString());
        request.addHeader("X-Actor-Role", "PLATFORM_ADMIN");
        request.addHeader("X-Venue-Ids", UUID.randomUUID().toString());
        request.addHeader("X-Session-Id", UUID.randomUUID().toString());

        VerifiedRequestContext context = resolver.resolveStaffContext(request);

        assertThat(context.tenantId()).isEqualTo(tenantId);
        assertThat(context.actorId()).isEqualTo(userId);
        assertThat(context.staffRole()).isEqualTo(StaffRole.STAFF.name());
        assertThat(context.organisationId()).isEqualTo(organisationId);
        assertThat(context.locationId()).isEqualTo(locationId);
        assertThat(context.departmentId()).isEqualTo(departmentId);
        assertThat(context.sessionId()).isNull();
    }

    @Test
    void staffContextFailsClosedWithoutVerifiedJwtState() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Tenant-Id", UUID.randomUUID().toString());
        request.addHeader("X-Actor-Role", "TENANT_ADMIN");

        assertThatThrownBy(() -> resolver.resolveStaffContext(request))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void mismatchedVerifiedStaffAndScopeAreRejected() {
        CurrentStaff.set(new CurrentStaff(UUID.randomUUID(), StaffRole.STAFF,
                UUID.randomUUID(), null, null, null, "verified-jti"));
        ScopeContext.set(new ScopeContext(StaffRole.TENANT_ADMIN,
                UUID.randomUUID(), null, null, null));

        assertThatThrownBy(() -> resolver.resolveStaffContext(new MockHttpServletRequest()))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("do not match");
    }

    @Test
    void mismatchedVerifiedHierarchyScopeIsRejected() {
        UUID tenantId = UUID.randomUUID();
        UUID organisationId = UUID.randomUUID();
        CurrentStaff.set(new CurrentStaff(UUID.randomUUID(), StaffRole.VENUE_MANAGER,
                tenantId, organisationId, UUID.randomUUID(), null, "verified-jti"));
        ScopeContext.set(new ScopeContext(StaffRole.VENUE_MANAGER,
                tenantId, organisationId, UUID.randomUUID(), null));

        assertThatThrownBy(() -> resolver.resolveStaffContext(new MockHttpServletRequest()))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("do not match");
    }

    @Test
    void customerContextFailsClosedUntilAStorageBackedVerifierIsInstalled() {
        when(verifierProvider.getIfAvailable()).thenReturn(null);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Tenant-Id", UUID.randomUUID().toString());
        request.addHeader("X-Session-Id", UUID.randomUUID().toString());

        assertThatThrownBy(() -> resolver.resolveCustomerContext(request))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("not configured");
        assertThatThrownBy(() -> resolver.resolveCustomerTenantOnlyContext(request))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("not configured");
    }

    @Test
    void customerContextUsesOnlyTheServerSideVerifierResult() {
        UUID tenantId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        CustomerContextVerifier verifier = mock(CustomerContextVerifier.class);
        when(verifierProvider.getIfAvailable()).thenReturn(verifier);
        HttpServletRequest request = new MockHttpServletRequest();
        when(verifier.resolveActiveSession(request))
                .thenReturn(VerifiedRequestContext.customer(tenantId, sessionId));

        VerifiedRequestContext context = resolver.resolveCustomerContext(request);

        assertThat(context.tenantId()).isEqualTo(tenantId);
        assertThat(context.sessionId()).isEqualTo(sessionId);
        assertThat(context.isCustomer()).isTrue();
    }

    @Test
    void customerVerifierMustReturnAnActiveSessionIdentity() {
        CustomerContextVerifier verifier = mock(CustomerContextVerifier.class);
        when(verifierProvider.getIfAvailable()).thenReturn(verifier);
        HttpServletRequest request = new MockHttpServletRequest();
        when(verifier.resolveActiveSession(request)).thenReturn(VerifiedRequestContext.staff(
                UUID.randomUUID(), UUID.randomUUID(), StaffRole.STAFF.name(), null, null, null));

        assertThatThrownBy(() -> resolver.resolveCustomerContext(request))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("active customer session");
    }
}
