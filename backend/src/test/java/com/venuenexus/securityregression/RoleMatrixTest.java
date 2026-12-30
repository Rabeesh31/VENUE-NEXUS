package com.venuenexus.securityregression;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.support.TestJwtConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Reads {@code /v3/api-docs} at test time and asserts every operation is present in
 * {@code src/test/resources/security/role-matrix.csv} and returns the expected HTTP status per role.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestJwtConfig.class)
class RoleMatrixTest {

    @Autowired private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void everyOpenApiOperationMatchesRoleMatrixCsv() throws Exception {
        String apiDocsJson = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode paths = objectMapper.readTree(apiDocsJson).path("paths");

        List<String> lines = Files.readAllLines(Path.of("src/test/resources/security/role-matrix.csv"));
        String[] headers = lines.getFirst().split(",");
        Map<String, Map<String, Integer>> matrix = new HashMap<>();
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.isEmpty()) continue;
            String[] cols = line.split(",");
            String key = cols[0] + " " + cols[1];
            Map<String, Integer> expected = new HashMap<>();
            for (int c = 2; c < headers.length; c++) {
                expected.put(headers[c], Integer.parseInt(cols[c]));
            }
            matrix.put(key, expected);
        }

        UUID tenantId = UUID.randomUUID();
        Map<String, String> tokens = Map.of(
                "STAFF", TestJwtConfig.issueToken(UUID.randomUUID(), tenantId, List.of(), List.of("STAFF"), null),
                "SUPERVISOR", TestJwtConfig.issueToken(UUID.randomUUID(), tenantId, List.of(), List.of("SUPERVISOR"), null),
                "VENUE_MANAGER", TestJwtConfig.issueToken(UUID.randomUUID(), tenantId, List.of(), List.of("VENUE_MANAGER"), null),
                "TENANT_ADMIN", TestJwtConfig.issueToken(UUID.randomUUID(), tenantId, List.of(), List.of("TENANT_ADMIN"), null),
                "PLATFORM_ADMIN", TestJwtConfig.issueToken(UUID.randomUUID(), null, List.of(), List.of("PLATFORM_ADMIN"), null)
        );

        Iterator<String> pathIter = paths.fieldNames();
        while (pathIter.hasNext()) {
            String path = pathIter.next();
            JsonNode methods = paths.path(path);
            Iterator<String> methodIter = methods.fieldNames();
            while (methodIter.hasNext()) {
                String method = methodIter.next().toUpperCase();
                String key = method + " " + path;
                assertThat(matrix).as("OpenAPI route missing from role-matrix.csv: %s", key).containsKey(key);

                for (Map.Entry<String, Integer> entry : matrix.get(key).entrySet()) {
                    String role = entry.getKey();
                    int expectedStatus = entry.getValue();
                    var req = request(org.springframework.http.HttpMethod.valueOf(method), path)
                            .contentType(MediaType.APPLICATION_JSON);
                    if ("POST".equals(method)) {
                        req.content("{}");
                    }
                    if (!"ANON".equals(role)) {
                        req.header("Authorization", "Bearer " + tokens.get(role));
                    }
                    int actual = mockMvc.perform(req).andReturn().getResponse().getStatus();
                    assertThat(actual).as("%s as %s", key, role).isEqualTo(expectedStatus);
                }
            }
        }
    }
}
