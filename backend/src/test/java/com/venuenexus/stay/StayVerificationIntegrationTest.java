package com.venuenexus.stay;

import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionKind;
import com.venuenexus.session.entity.SessionState;
import com.venuenexus.session.repository.CustomerSessionRepository;
import com.venuenexus.session.service.SessionService;
import com.venuenexus.stay.entity.Stay;
import com.venuenexus.stay.entity.StayStatus;
import com.venuenexus.stay.repository.StayRepository;
import com.venuenexus.stay.service.ScanClaims;
import com.venuenexus.stay.service.ScanContextVerifier;
import com.venuenexus.stay.service.StayCodeService;
import com.venuenexus.support.TestJwtConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestJwtConfig.class)
class StayVerificationIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private StayRepository stayRepository;
    @Autowired private CustomerSessionRepository sessionRepository;
    @Autowired private StayCodeService stayCodeService;
    @Autowired private ScanContextVerifier scanContextVerifier;
    @Autowired private SessionService sessionService;

    private UUID tenantId;
    private UUID venueId;
    private UUID resourceId;
    private Stay stay;
    private String plainCode;
    private String scanContext;

    @BeforeEach
    void setUp() {
        sessionRepository.deleteAll();
        stayRepository.deleteAll();
        tenantId = UUID.randomUUID();
        venueId = UUID.randomUUID();
        resourceId = UUID.randomUUID();
        var issued = stayCodeService.issue();
        plainCode = issued.plainCode();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        stay = stayRepository.save(Stay.builder()
                .tenantId(tenantId)
                .venueId(venueId)
                .resourceId(resourceId)
                .guestName("Test Guest")
                .stayCodeHash(issued.hash())
                .checkInAt(now.minusHours(1))
                .checkOutAt(now.plusDays(1))
                .status(StayStatus.ACTIVE)
                .createdBy(UUID.randomUUID())
                .build());
        scanContext = scanContextVerifier.sign(new ScanClaims(tenantId, venueId, resourceId, Instant.now().plusSeconds(600)));
    }

    @Test
    void wrongCodeThreeTimesLocksStay() throws Exception {
        String wrong = plainCode.equals("000000") ? "111111" : "000000";

        mockMvc.perform(post("/api/v1/public/stays/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scanContext":"%s","stayCode":"%s"}""".formatted(scanContext, wrong)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("STAY_CODE_INVALID"))
                .andExpect(jsonPath("$.details[0].field").value("attemptsLeft"))
                .andExpect(jsonPath("$.details[0].issue").value("2"));

        mockMvc.perform(post("/api/v1/public/stays/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scanContext":"%s","stayCode":"%s"}""".formatted(scanContext, wrong)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("STAY_CODE_INVALID"))
                .andExpect(jsonPath("$.details[0].issue").value("1"));

        mockMvc.perform(post("/api/v1/public/stays/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scanContext":"%s","stayCode":"%s"}""".formatted(scanContext, wrong)))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("STAY_LOCKED"));

        // Even the right code is now rejected while locked
        mockMvc.perform(post("/api/v1/public/stays/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scanContext":"%s","stayCode":"%s"}""".formatted(scanContext, plainCode)))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("STAY_LOCKED"));
    }

    @Test
    void allowsMaxFourStaySessionsAndRevokeLeavesRestaurantSessionsUntouched() throws Exception {
        // Insert an existing restaurant GUEST_TABLE session
        CustomerSession restaurant = sessionRepository.save(CustomerSession.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .venueId(venueId)
                .resourceId(resourceId)
                .stayId(null)
                .sessionKind(SessionKind.GUEST_TABLE)
                .state(SessionState.ACTIVE)
                .mobileMasked("+91****1234")
                .mobileHash("a".repeat(64))
                .createdAt(Instant.now())
                .lastActivityAt(Instant.now())
                .idleExpiresAt(Instant.now().plusSeconds(1800))
                .absoluteExpiresAt(Instant.now().plusSeconds(3600))
                .build());

        for (int i = 0; i < 4; i++) {
            mockMvc.perform(post("/api/v1/public/stays/verify")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"scanContext":"%s","stayCode":"%s"}""".formatted(scanContext, plainCode)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.sessionKind").value("STAY"))
                    .andExpect(jsonPath("$.state").value("ACTIVE"));
        }

        // 5th session blocked
        mockMvc.perform(post("/api/v1/public/stays/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scanContext":"%s","stayCode":"%s"}""".formatted(scanContext, plainCode)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STAY_SESSION_LIMIT"));

        int revoked = sessionService.revokeByStay(tenantId, stay.getId());
        assertThat(revoked).isEqualTo(4);
        assertThat(sessionRepository.findById(restaurant.getId())).get()
                .extracting(CustomerSession::getState)
                .isEqualTo(SessionState.ACTIVE);
    }
}
