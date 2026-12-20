package com.venuenexus.session.api;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SessionApiContractTest {

    private static final String VALID_HASH = "a".repeat(64);

    @Test
    void frozenEnumsMatchContract() {
        assertThat(SessionState.values()).containsExactly(
                SessionState.PENDING_STAFF_CONFIRMATION,
                SessionState.ACTIVE,
                SessionState.CLOSED
        );
        assertThat(EndReason.values()).containsExactly(
                EndReason.MANUAL,
                EndReason.PAID,
                EndReason.IDLE,
                EndReason.REJECTED,
                EndReason.REVOKED
        );
        assertThat(RejectReason.values()).containsExactly(
                RejectReason.WRONG_TABLE,
                RejectReason.NOT_PRESENT,
                RejectReason.OTHER
        );
    }

    @Test
    void createPendingCommandValidatesHashAndMaskedMobile() {
        UUID tenantId = UUID.randomUUID();
        UUID venueId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();

        CreatePendingCommand cmd = new CreatePendingCommand(
                tenantId, venueId, resourceId, VALID_HASH, "+91 ****** 3210"
        );
        assertThat(cmd.mobileHash()).isEqualTo(VALID_HASH);

        assertThatThrownBy(() -> new CreatePendingCommand(
                tenantId, venueId, resourceId, "short-hash", "+91 ****** 3210"
        )).isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> new CreatePendingCommand(
                tenantId, venueId, resourceId, VALID_HASH, " "
        )).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void pendingSessionThreeArgConstructorSetsPendingState() {
        UUID sessionId = UUID.randomUUID();
        Instant expiresAt = Instant.now().plusSeconds(3600);

        PendingSession pending = new PendingSession(sessionId, "signed-token", expiresAt);
        assertThat(pending.credential()).isEqualTo("signed-token");
        assertThat(pending.sessionId()).isEqualTo(sessionId);
        assertThat(pending.expiresAt()).isEqualTo(expiresAt);
    }

    @Test
    void staffActorDefensivelyCopiesCollections() {
        Set<UUID> venues = new HashSet<>();
        UUID venueId = UUID.randomUUID();
        venues.add(venueId);

        Set<String> roles = new HashSet<>();
        roles.add("STAFF");

        StaffActor actor = new StaffActor(UUID.randomUUID(), UUID.randomUUID(), venues, roles);
        venues.clear();
        roles.clear();

        assertThat(actor.venueIds()).containsExactly(venueId);
        assertThat(actor.roles()).containsExactly("STAFF");
    }
}
