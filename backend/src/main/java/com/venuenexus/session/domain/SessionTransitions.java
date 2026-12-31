package com.venuenexus.session.domain;

import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionEndReason;
import com.venuenexus.session.entity.SessionState;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Table-driven lifecycle transition rules preserving Phase 4's 7 database {@link SessionState} values
 * while exposing the frozen 3-state {@link com.venuenexus.session.api.SessionState} API view.
 */
public final class SessionTransitions {

    private static final Map<SessionState, Set<SessionEndReason>> ALLOWED_CLOSURES = new EnumMap<>(SessionState.class);

    static {
        ALLOWED_CLOSURES.put(
                SessionState.PENDING_OTP,
                EnumSet.of(SessionEndReason.REJECTED, SessionEndReason.REVOKED, SessionEndReason.MANUAL)
        );
        ALLOWED_CLOSURES.put(
                SessionState.PENDING_STAFF_CONFIRMATION,
                EnumSet.of(SessionEndReason.REJECTED, SessionEndReason.REVOKED, SessionEndReason.MANUAL)
        );
        ALLOWED_CLOSURES.put(
                SessionState.ACTIVE,
                EnumSet.of(SessionEndReason.MANUAL, SessionEndReason.IDLE, SessionEndReason.PAID, SessionEndReason.REVOKED)
        );
        ALLOWED_CLOSURES.put(SessionState.ENDED_MANUAL, EnumSet.noneOf(SessionEndReason.class));
        ALLOWED_CLOSURES.put(SessionState.ENDED_PAID, EnumSet.noneOf(SessionEndReason.class));
        ALLOWED_CLOSURES.put(SessionState.EXPIRED, EnumSet.noneOf(SessionEndReason.class));
        ALLOWED_CLOSURES.put(SessionState.REVOKED, EnumSet.noneOf(SessionEndReason.class));
    }

    private SessionTransitions() {
    }

    public static boolean isClosed(SessionState state) {
        return state == SessionState.ENDED_MANUAL
                || state == SessionState.ENDED_PAID
                || state == SessionState.EXPIRED
                || state == SessionState.REVOKED;
    }

    public static boolean isAllowed(SessionState from, SessionState to, SessionEndReason endReason) {
        if (from == null || to == null || isClosed(from)) {
            return false;
        }
        if (to == SessionState.ACTIVE) {
            return (from == SessionState.PENDING_OTP || from == SessionState.PENDING_STAFF_CONFIRMATION)
                    && endReason == null;
        }
        if (isClosed(to)) {
            if (endReason == null) {
                return false;
            }
            if (!ALLOWED_CLOSURES.getOrDefault(from, Set.of()).contains(endReason)) {
                return false;
            }
            return to == entityStateForEndReason(endReason);
        }
        return false;
    }

    public static void assertAllowed(SessionState from, SessionState to, SessionEndReason endReason) {
        if (!isAllowed(from, to, endReason)) {
            throw new InvalidSessionTransitionException(
                    "Invalid session state transition from " + Objects.toString(from, "NONE")
                            + " to " + to + (endReason != null ? " (" + endReason + ")" : "")
            );
        }
    }

    public static SessionState entityStateForEndReason(SessionEndReason endReason) {
        return switch (endReason) {
            case MANUAL -> SessionState.ENDED_MANUAL;
            case PAID -> SessionState.ENDED_PAID;
            case IDLE -> SessionState.EXPIRED;
            case REJECTED, REVOKED -> SessionState.REVOKED;
        };
    }

    public static SessionEndReason toEntityEndReason(EndReason endReason) {
        return endReason == null ? null : SessionEndReason.valueOf(endReason.name());
    }

    public static EndReason toApiEndReason(SessionEndReason endReason) {
        return endReason == null ? null : EndReason.valueOf(endReason.name());
    }

    public static com.venuenexus.session.api.SessionState toApiState(SessionState state) {
        if (state == null) {
            return null;
        }
        if (state == SessionState.ACTIVE) {
            return com.venuenexus.session.api.SessionState.ACTIVE;
        }
        if (isClosed(state)) {
            return com.venuenexus.session.api.SessionState.CLOSED;
        }
        return com.venuenexus.session.api.SessionState.PENDING_STAFF_CONFIRMATION;
    }

    public static void apply(
            CustomerSession session,
            SessionState targetState,
            SessionEndReason targetEndReason,
            UUID actorId,
            Instant now
    ) {
        Objects.requireNonNull(session, "session must not be null");
        Objects.requireNonNull(now, "now must not be null");
        assertAllowed(session.getState(), targetState, targetEndReason);

        OffsetDateTime utcNow = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        session.setState(targetState);
        session.setUpdatedAt(utcNow);
        if (targetState == SessionState.ACTIVE) {
            session.setConfirmedBy(actorId);
            session.setActivatedAt(utcNow);
            session.setLastActivityAt(utcNow);
        } else if (isClosed(targetState)) {
            session.setEndedAt(utcNow);
            session.setEndReason(targetEndReason);
        }
    }

    public static SessionView toView(CustomerSession session) {
        return new SessionView(
                session.getId(),
                session.getTenantId(),
                session.getVenueId(),
                session.getResourceId(),
                session.getMobileMasked(),
                toApiState(session.getState()),
                toApiEndReason(session.getEndReason()),
                session.getConfirmedBy(),
                toInstant(session.getCreatedAt()),
                toInstant(session.getActivatedAt()),
                toInstant(session.getLastActivityAt()),
                toInstant(session.getExpiresAt()),
                toInstant(session.getEndedAt())
        );
    }

    private static Instant toInstant(OffsetDateTime time) {
        return time == null ? null : time.toInstant();
    }
}
