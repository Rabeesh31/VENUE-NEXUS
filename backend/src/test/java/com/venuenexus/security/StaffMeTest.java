package com.venuenexus.security;

import com.venuenexus.support.TestJwtConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestJwtConfig.class)
class StaffMeTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void unauthenticatedStaffMeReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/staff/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void staffMeReturnsClaimsAndNarrowedPermissions() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID venueId = UUID.randomUUID();
        String token = TestJwtConfig.issueToken(userId, tenantId, List.of(venueId),
                List.of("VENUE_MANAGER"), List.of("ORDER_MANAGE", "AI_ADMIN"));

        mockMvc.perform(get("/api/v1/staff/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.tenantId").value(tenantId.toString()))
                .andExpect(jsonPath("$.venueIds[0]").value(venueId.toString()))
                .andExpect(jsonPath("$.roles[0]").value("VENUE_MANAGER"))
                .andExpect(jsonPath("$.permissions.length()").value(1))
                .andExpect(jsonPath("$.permissions[0]").value("ORDER_MANAGE"));
    }

    @Test
    void denyAllBlocksUnknownPathsOutsideApiV1() throws Exception {
        mockMvc.perform(get("/secret/admin"))
                .andExpect(status().isUnauthorized());
    }
}
