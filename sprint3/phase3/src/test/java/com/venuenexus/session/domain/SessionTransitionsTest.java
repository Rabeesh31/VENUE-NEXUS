package com.venuenexus.session.domain;

import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.SessionState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SessionTransitionsTest {

    record TransitionCase(SessionState from, SessionState to, EndReason endReason, boolean expectedAllowed) {
    }

    private static final Set<TransitionCase> VALID_CASES = Set.of(
            new TransitionCase(null, SessionState.PENDING_STAFF_CONFIRMATION, null, true),
            new TransitionCase(SessionState.PENDING_STAFF_CONFIRMATION, SessionState.ACTIVE, null, true),
            new TransitionCase(SessionState.PENDING_STAFF_CONFIRMATION, SessionState.CLOSED, EndReason.REJECTED, true),
            new TransitionCase(SessionState.PENDING_STAFF_CONFIRMATION, SessionState.CLOSED, EndReason.REVOKED, true),
            new TransitionCase(SessionState.PENDING_STAFF_CONFIRMATION, SessionState.CLOSED, EndReason.MANUAL, true),
            new TransitionCase(SessionState.ACTIVE, SessionState.CLOSED, EndReason.MANUAL, true),
            new TransitionCase(SessionState.ACTIVE, SessionState.CLOSED, EndReason.IDLE, true),
            new TransitionCase(SessionState.ACTIVE, SessionState.CLOSED, EndReason.PAID, true),
            new TransitionCase(SessionState.ACTIVE, SessionState.CLOSED, EndReason.REVOKED, true)
    );

    static Stream<TransitionCase> allTransitionCombinations() {
        List<SessionState> fromStates = new ArrayList<>();
        fromStates.add(null);
        fromStates.addAll(List.of(SessionState.values()));

        List<EndReason> reasons = new ArrayList<>();
        reasons.add(null);
        reasons.addAll(List.of(EndReason.values()));

        List<TransitionCase> cases = new ArrayList<>();
        for (SessionState from : fromStates) {
            for (SessionState to : SessionState.values()) {
                for (EndReason reason : reasons) {
                    boolean expected = VALID_CASES.contains(new TransitionCase(from, to, reason, true));
                    cases.add(new TransitionCase(from, to, reason, expected));
                }
            }
        }
        return cases.stream();
    }

    @ParameterizedTest
    @MethodSource("allTransitionCombinations")
    void validatesEveryStateTransitionPair(TransitionCase tc) {
        assertThat(SessionTransitions.isAllowed(tc.from(), tc.to(), tc.endReason()))
                .as("from=%s to=%s endReason=%s", tc.from(), tc.to(), tc.endReason())
                .isEqualTo(tc.expectedAllowed());

        if (tc.expectedAllowed()) {
            SessionTransitions.assertAllowed(tc.from(), tc.to(), tc.endReason());
        } else {
            assertThatThrownBy(() -> SessionTransitions.assertAllowed(tc.from(), tc.to(), tc.endReason()))
                    .isInstanceOf(InvalidSessionTransitionException.class)
                    .hasMessageContaining("Invalid session state transition");
        }
    }

    @Test
    void endReasonMappingFollowsAssumptionA1() {
        assertThat(EndReasonMapping.forPendingConfirmationTimeout()).isEqualTo(EndReason.REVOKED);
        assertThat(EndReasonMapping.forIdleTimeout()).isEqualTo(EndReason.IDLE);
        assertThat(EndReasonMapping.forAbsoluteExpiry()).isEqualTo(EndReason.IDLE);
        assertThat(EndReasonMapping.forResourceRevocation()).isEqualTo(EndReason.REVOKED);
    }
}
