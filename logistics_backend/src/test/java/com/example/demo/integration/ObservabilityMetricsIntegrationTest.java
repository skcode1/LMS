package com.example.demo.integration;

import com.example.demo.dto.EtaSimulationRequest;
import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import com.example.demo.security.JwtUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureObservability
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "osrm.base-url=http://127.0.0.1:1",
        "osrm.connect-timeout-ms=200",
        "osrm.read-timeout-ms=200",
        "osrm.retry.max-attempts=1",
        "osrm.retry.backoff-ms=0",
        "osrm.fallback.enabled=true"
})
class ObservabilityMetricsIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private MeterRegistry meterRegistry;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private ObjectMapper objectMapper;

    private String operatorToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();
        userRepository.save(new User("obs-op@virex.com", passwordEncoder.encode("secret123"), User.Role.OPERATOR));
        userRepository.save(new User("obs-admin@virex.com", passwordEncoder.encode("secret123"), User.Role.ADMIN));
        operatorToken = jwtUtil.generateToken("obs-op@virex.com", "OPERATOR");
        adminToken = jwtUtil.generateToken("obs-admin@virex.com", "ADMIN");
    }

    @Test
    void customMetricsAreRecordedAndExposedViaActuatorPrometheus() throws Exception {
        mockMvc.perform(get("/api/routes")
                        .header("Authorization", "Bearer " + operatorToken)
                        .param("sourceLng", "80.2707")
                        .param("sourceLat", "13.0827")
                        .param("destLng", "77.5946")
                        .param("destLat", "12.9716"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fallback").value(true));

        EtaSimulationRequest simReq = new EtaSimulationRequest();
        simReq.setDistanceKm(250.0);
        simReq.setAverageSpeedKmh(55.0);
        simReq.setSimulations(1000);
        mockMvc.perform(post("/api/eta/simulate")
                        .header("Authorization", "Bearer " + operatorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(simReq)))
                .andExpect(status().isOk());

        Counter osrmFallbackCounter = meterRegistry.find("osrm.requests.total")
                .tag("outcome", "fallback")
                .counter();
        assertNotNull(osrmFallbackCounter);
        assertTrue(osrmFallbackCounter.count() >= 1.0);

        Counter etaSimCounter = meterRegistry.find("eta.simulations.total")
                .tag("routing_source", "REQUEST_OVERRIDE")
                .counter();
        assertNotNull(etaSimCounter);
        assertTrue(etaSimCounter.count() >= 1.0);

        // Internal loopback scrape succeeds without JWT
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("osrm_requests_total")))
                .andExpect(content().string(containsString("eta_simulations_total")))
                .andExpect(content().string(containsString("websocket_sessions_active")))
                .andExpect(content().string(containsString("http_server_requests_seconds_bucket")));
    }

    @Test
    void prometheusEndpointBlocksUnauthenticatedExternalRequestsWhilePermittingAdminAndHealth() throws Exception {
        mockMvc.perform(get("/actuator/prometheus")
                        .with(req -> {
                            req.setRemoteAddr("8.8.8.8");
                            return req;
                        }))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/actuator/prometheus")
                        .header("Authorization", "Bearer " + adminToken)
                        .with(req -> {
                            req.setRemoteAddr("8.8.8.8");
                            return req;
                        }))
                .andExpect(status().isOk());

        mockMvc.perform(get("/actuator/health/liveness")
                        .with(req -> {
                            req.setRemoteAddr("8.8.8.8");
                            return req;
                        }))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
