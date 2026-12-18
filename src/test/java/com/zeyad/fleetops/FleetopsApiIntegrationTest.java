package com.zeyad.fleetops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = {
        "app.seed.admin.enabled=true",
        "app.seed.admin.username=root",
        "app.seed.admin.password=test-admin-password",
        "app.jwt.secret=integration-test-secret-key-that-is-long-enough",
        "app.devices.offline-after=PT1H",
        "app.devices.heartbeat-check-interval=PT1H"
})
@AutoConfigureMockMvc
class FleetopsApiIntegrationTest {

    private static EmbeddedPostgres postgres;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        try {
            postgres = EmbeddedPostgres.builder().start();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        registry.add("spring.datasource.url", () -> postgres.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    // ---------------------------------------------------------------- helpers

    private String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private String register(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", username, "password", "password123"))))
                .andExpect(status().isCreated())
                .andReturn();
        return json(result).get("accessToken").asText();
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return json(result).get("accessToken").asText();
    }

    private UUID createDevice(String token, String name, String serial) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/devices")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "model", "TestBot",
                                "serialNumber", serial,
                                "location", "Lab"))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(json(result).get("id").asText());
    }

    private JsonNode createRule(String token, Map<String, Object> body) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/alert-rules")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn();
        return json(result);
    }

    private JsonNode ingest(String token, Map<String, Object> body) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/telemetry")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn();
        return json(result);
    }

    // ---------------------------------------------------------------- tests

    @Test
    void authFlowValidatesCredentialsAndProtectsEndpoints() throws Exception {
        String username = unique("operator");
        String token = register(username);

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(username))
                .andExpect(jsonPath("$.role").value("OPERATOR"));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", username, "password", "password123"))))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", unique("short"), "password", "short"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").exists());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", username, "password", "wrong-password"))))
                .andExpect(status().isUnauthorized());

        String freshToken = login(username, "password123");
        assertThat(freshToken).isNotBlank();

        mockMvc.perform(get("/api/v1/devices")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/devices").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());

        // Operational endpoints are intentionally unauthenticated so orchestrators and the
        // internal Prometheus scraper can reach them without minting expiring JWTs.
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("fleetops-backend")));
    }

    @Test
    void adminSeederCreatesAdminAndOnlyAdminCanDeleteDevices() throws Exception {
        String adminToken = login("root", "test-admin-password");
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));

        String operatorToken = register(unique("operator"));
        UUID deviceId = createDevice(operatorToken, "Deletable", unique("SN-DEL"));

        mockMvc.perform(delete("/api/v1/devices/" + deviceId)
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/devices/" + deviceId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/devices/" + deviceId)
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void telemetryIngestionEvaluatesRulesAndAlertsCanBeAcknowledged() throws Exception {
        String token = register(unique("operator"));
        String adminToken = login("root", "test-admin-password");
        String serial = unique("SN");
        UUID deviceId = createDevice(token, "Arm-01", serial);

        createRule(adminToken, Map.of(
                "name", "High vibration",
                "metric", "VIBRATION_MM_S",
                "operator", "GT",
                "threshold", 10.0,
                "severity", "HIGH"));

        JsonNode triggered = ingest(token, Map.of(
                "deviceId", deviceId.toString(),
                "temperatureC", 50.0,
                "vibrationMmS", 12.5));
        assertThat(triggered.at("/telemetry/id").asLong()).isPositive();
        assertThat(triggered.at("/telemetry/deviceId").asText()).isEqualTo(deviceId.toString());
        assertThat(triggered.at("/triggeredAlerts")).hasSize(1);
        JsonNode alert = triggered.at("/triggeredAlerts/0");
        assertThat(alert.get("severity").asText()).isEqualTo("HIGH");
        assertThat(alert.get("status").asText()).isEqualTo("OPEN");
        assertThat(alert.get("metric").asText()).isEqualTo("VIBRATION_MM_S");
        assertThat(alert.get("message").asText()).contains("Arm-01").contains("12.50");
        String alertId = alert.get("id").asText();

        mockMvc.perform(get("/api/v1/devices/" + deviceId).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ONLINE"))
                .andExpect(jsonPath("$.lastSeenAt").isNotEmpty());

        // Second sample below threshold, addressed by serial number, must not alert.
        JsonNode quiet = ingest(token, Map.of(
                "serialNumber", serial,
                "vibrationMmS", 2.0));
        assertThat(quiet.at("/triggeredAlerts")).isEmpty();
        assertThat(quiet.at("/telemetry/deviceId").asText()).isEqualTo(deviceId.toString());

        mockMvc.perform(get("/api/v1/alerts")
                        .param("deviceId", deviceId.toString())
                        .param("status", "OPEN")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(alertId));

        mockMvc.perform(get("/api/v1/devices/" + deviceId + "/telemetry")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2));

        mockMvc.perform(post("/api/v1/alerts/" + alertId + "/acknowledge")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACKNOWLEDGED"))
                .andExpect(jsonPath("$.acknowledgedBy").isNotEmpty())
                .andExpect(jsonPath("$.acknowledgedAt").isNotEmpty());

        mockMvc.perform(post("/api/v1/alerts/" + alertId + "/acknowledge")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/v1/alerts")
                        .param("deviceId", deviceId.toString())
                        .param("status", "OPEN")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    void deviceScopedRulesAndRuleTogglingWork() throws Exception {
        String token = register(unique("operator"));
        String adminToken = login("root", "test-admin-password");
        UUID arm = createDevice(token, "Arm-A", unique("SN-A"));
        UUID armB = createDevice(token, "Arm-B", unique("SN-B"));

        // Operators cannot configure alert rules.
        mockMvc.perform(post("/api/v1/alert-rules")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Forbidden",
                                "metric", "TEMPERATURE_C",
                                "operator", "GT",
                                "threshold", 80.0,
                                "severity", "HIGH"))))
                .andExpect(status().isForbidden());

        JsonNode scopedRule = createRule(adminToken, Map.of(
                "name", "Arm-A overheating",
                "metric", "TEMPERATURE_C",
                "operator", "GT",
                "threshold", 80.0,
                "severity", "HIGH",
                "deviceId", arm.toString()));
        String ruleId = scopedRule.get("id").asText();
        assertThat(scopedRule.get("enabled").asBoolean()).isTrue();

        createRule(adminToken, Map.of(
                "name", "Any arm low battery",
                "metric", "BATTERY_PCT",
                "operator", "LTE",
                "threshold", 20.0,
                "severity", "CRITICAL"));

        // Device-scoped rule must not fire for Arm-B.
        JsonNode armBResult = ingest(token, Map.of("deviceId", armB.toString(), "temperatureC", 120.0));
        assertThat(armBResult.at("/triggeredAlerts")).isEmpty();

        // Both rules fire for Arm-A.
        JsonNode armResult = ingest(token, Map.of(
                "deviceId", arm.toString(),
                "temperatureC", 90.0,
                "batteryPct", 10.0));
        assertThat(armResult.at("/triggeredAlerts")).hasSize(2);

        mockMvc.perform(patch("/api/v1/alert-rules/" + ruleId + "/enabled")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));

        JsonNode afterDisable = ingest(token, Map.of(
                "deviceId", arm.toString(),
                "temperatureC", 99.0,
                "batteryPct", 50.0));
        assertThat(afterDisable.at("/triggeredAlerts")).isEmpty();

        mockMvc.perform(get("/api/v1/alert-rules").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/v1/alert-rules/" + ruleId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/v1/alert-rules/" + ruleId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void validationAndErrorResponsesAreConsistent() throws Exception {
        String token = register(unique("operator"));

        // Blank device name -> 400 with field errors.
        mockMvc.perform(post("/api/v1/devices")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "  ",
                                "serialNumber", unique("SN")))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists());

        // Duplicate serial number -> 409.
        String serial = unique("SN");
        createDevice(token, "First", serial);
        mockMvc.perform(post("/api/v1/devices")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Second",
                                "serialNumber", serial))))
                .andExpect(status().isConflict());

        // Telemetry: ambiguous device reference -> 400.
        UUID deviceId = createDevice(token, "Valid", unique("SN"));
        Map<String, Object> both = new LinkedHashMap<>();
        both.put("deviceId", deviceId.toString());
        both.put("serialNumber", "SN-1");
        both.put("temperatureC", 20.0);
        mockMvc.perform(post("/api/v1/telemetry")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(both)))
                .andExpect(status().isBadRequest());

        // Telemetry: no metrics -> 400.
        mockMvc.perform(post("/api/v1/telemetry")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("deviceId", deviceId.toString()))))
                .andExpect(status().isBadRequest());

        // Telemetry: out-of-range metric -> 400 with field error.
        mockMvc.perform(post("/api/v1/telemetry")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "deviceId", deviceId.toString(),
                                "batteryPct", 150.0))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.batteryPct").exists());

        // Telemetry: unknown device -> 404.
        mockMvc.perform(post("/api/v1/telemetry")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "deviceId", UUID.randomUUID().toString(),
                                "temperatureC", 20.0))))
                .andExpect(status().isNotFound());

        // Telemetry history: reversed range -> 400.
        mockMvc.perform(get("/api/v1/devices/" + deviceId + "/telemetry")
                        .param("from", "2026-12-18T12:00:00Z")
                        .param("to", "2026-12-18T10:00:00Z")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());

        // Unknown rule -> 404 (for an admin), malformed UUID path -> 400.
        String adminToken = login("root", "test-admin-password");
        mockMvc.perform(delete("/api/v1/alert-rules/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/devices/not-a-uuid")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
    }

    @Test
    void telemetryHistorySupportsTimeRangeFiltering() throws Exception {
        String token = register(unique("operator"));
        UUID deviceId = createDevice(token, "Logger", unique("SN-LOG"));

        List<Map<String, Object>> samples = List.of(
                Map.of("deviceId", deviceId.toString(), "ts", "2026-12-18T10:00:00Z", "temperatureC", 20.0),
                Map.of("deviceId", deviceId.toString(), "ts", "2026-12-18T11:00:00Z", "temperatureC", 21.0),
                Map.of("deviceId", deviceId.toString(), "ts", "2026-12-18T12:00:00Z", "temperatureC", 22.0));
        for (Map<String, Object> sample : samples) {
            ingest(token, sample);
        }

        mockMvc.perform(get("/api/v1/devices/" + deviceId + "/telemetry")
                        .param("from", "2026-12-18T10:30:00Z")
                        .param("to", "2026-12-18T11:30:00Z")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].temperatureC").value(21.0));
    }
}
