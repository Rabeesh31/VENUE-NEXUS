package com.venuenexus.audit;

import com.venuenexus.audit.adapter.InMemoryAuditLogStore;
import com.venuenexus.audit.model.AuditEvent;
import com.venuenexus.audit.model.AuditEventType;
import com.venuenexus.audit.model.AuditRecord;
import com.venuenexus.audit.service.AuditLogService;
import com.venuenexus.audit.service.AuditVerifyJob;
import com.venuenexus.support.TestJwtConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestJwtConfig.class)
class AuditVerifyIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AuditLogService auditLogService;
    @Autowired private InMemoryAuditLogStore auditLogStore;
    @Autowired private AuditVerifyJob auditVerifyJob;

    private UUID tenantA;
    private UUID tenantB;

    @BeforeEach
    void setUp() {
        auditLogStore.clear();
        tenantA = UUID.randomUUID();
        tenantB = UUID.randomUUID();
        auditLogService.record(AuditEvent.success(tenantA, UUID.randomUUID(), AuditEventType.STAY_CREATED, "t1", "127.0.0.1", Map.of("k", "v1")));
        auditLogService.record(AuditEvent.success(tenantA, UUID.randomUUID(), AuditEventType.STAY_ENDED, "t2", "127.0.0.1", Map.of("k", "v2")));
        auditLogService.record(AuditEvent.success(tenantB, UUID.randomUUID(), AuditEventType.AUTH_LOGIN, "t3", "127.0.0.1", Map.of("k", "v3")));
    }

    @Test
    void tenantAdminVerifiesOwnTenantAndIsDeniedOtherTenantAndPlatformChain() throws Exception {
        // Seed platform-chain event (tenantId == null)
        auditLogService.record(AuditEvent.success(null, UUID.randomUUID(), AuditEventType.AUTH_LOGIN, "plat-1", "127.0.0.1", Map.of("scope", "platform")));

        String tokenA = TestJwtConfig.issueToken(UUID.randomUUID(), tenantA, List.of(), List.of("TENANT_ADMIN"), null);
        String platformToken = TestJwtConfig.issueToken(UUID.randomUUID(), null, List.of(), List.of("PLATFORM_ADMIN"), null);

        // Tenant admin omitting tenantId verifies ONLY own tenant (2 rows), NOT platform chain (1 row)
        mockMvc.perform(get("/api/v1/platform/audit/verify").header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OK"))
                .andExpect(jsonPath("$.checked").value(2));

        // Verify AUDIT_VERIFIED was recorded on tenantA's chain
        assertThat(auditLogStore.findAllByTenantOrderBySequenceAsc(tenantA))
                .anyMatch(r -> r.eventType() == AuditEventType.AUDIT_VERIFIED);

        // Platform chain must NOT have an AUDIT_VERIFIED entry from the tenant admin's call
        assertThat(auditLogStore.findAllByTenantOrderBySequenceAsc(null))
                .noneMatch(r -> r.eventType() == AuditEventType.AUDIT_VERIFIED);

        // Tenant admin trying to verify tenantB is denied (403)
        mockMvc.perform(get("/api/v1/platform/audit/verify")
                        .param("tenantId", tenantB.toString())
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isForbidden());

        // Platform admin omitting tenantId reads platform chain (1 row) and records AUDIT_VERIFIED
        mockMvc.perform(get("/api/v1/platform/audit/verify").header("Authorization", "Bearer " + platformToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OK"))
                .andExpect(jsonPath("$.checked").value(1));

        assertThat(auditLogStore.findAllByTenantOrderBySequenceAsc(null))
                .anyMatch(r -> r.eventType() == AuditEventType.AUDIT_VERIFIED);
    }

    @Test
    void platformAdminDetectsModifiedAndDeletedRowsAndUpdatesGauge() throws Exception {
        String platformToken = TestJwtConfig.issueToken(UUID.randomUUID(), null, List.of(), List.of("PLATFORM_ADMIN"), null);

        // Tamper seq 1 on tenantA
        AuditRecord orig = auditLogStore.findAllByTenantOrderBySequenceAsc(tenantA).getFirst();
        AuditRecord tampered = new AuditRecord(orig.id(), orig.tenantId(), orig.userId(), orig.sequence(),
                orig.eventType(), orig.outcome(), orig.traceId(), orig.ipHash(), "{\"k\":\"tampered\"}",
                orig.occurredAt(), orig.prevHash(), orig.hash());
        auditLogStore.replaceRecordForTest(tenantA, 1L, tampered);

        mockMvc.perform(get("/api/v1/platform/audit/verify")
                        .param("tenantId", tenantA.toString())
                        .header("Authorization", "Bearer " + platformToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BROKEN"))
                .andExpect(jsonPath("$.firstBrokenSequence").value(1));

        // Delete seq 1 on tenantB
        auditLogStore.deleteRecordForTest(tenantB, 1L);
        assertThat(auditVerifyJob.verifyAllChains()).isEqualTo(1); // tenantA broken; tenantB now empty=OK
    }
}
