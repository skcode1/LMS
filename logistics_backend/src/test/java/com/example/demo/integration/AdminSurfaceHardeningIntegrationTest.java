package com.example.demo.integration;

import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import com.example.demo.security.JwtUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureObservability
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "springdoc.api-docs.enabled=false",
        "springdoc.swagger-ui.enabled=false",
        "management.endpoints.web.exposure.include=health,info,prometheus",
        "management.endpoint.health.show-details=when-authorized",
        "management.endpoint.health.show-components=when-authorized",
        "management.endpoint.health.roles=ADMIN",
        "management.endpoint.health.probes.enabled=true",
        "management.health.redis.enabled=false",
        "management.endpoint.env.enabled=false",
        "management.endpoint.configprops.enabled=false",
        "management.endpoint.beans.enabled=false",
        "management.endpoint.heapdump.enabled=false",
        "management.endpoint.threaddump.enabled=false",
        "management.endpoint.mappings.enabled=false"
})
class AdminSurfaceHardeningIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private ObjectMapper objectMapper;

    private String adminToken;
    private String customerToken;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();
        userRepository.save(new User("harden-admin@virex.com", passwordEncoder.encode("secret123"), User.Role.ADMIN));
        userRepository.save(new User("harden-cust@virex.com", passwordEncoder.encode("secret123"), User.Role.CUSTOMER));
        adminToken = jwtUtil.generateToken("harden-admin@virex.com", "ADMIN");
        customerToken = jwtUtil.generateToken("harden-cust@virex.com", "CUSTOMER");
    }

    @Test
    void swaggerAndOpenApiAreBlockedAndDisabledInProdSettings() throws Exception {
        for (String path : new String[]{"/swagger-ui/index.html", "/swagger-ui.html", "/v3/api-docs", "/swagger-resources/configuration/ui"}) {
            mockMvc.perform(get(path))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get(path)
                            .header("Authorization", "Bearer " + customerToken))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get(path)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    void actuatorHealthHidesComponentsAndInternalDetails() throws Exception {
        for (String path : new String[]{"/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness"}) {
            MvcResult result = mockMvc.perform(get(path))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"))
                    .andReturn();

            String body = result.getResponse().getContentAsString();
            JsonNode json = objectMapper.readTree(body);
            assertFalse(json.has("components"), path + " must not expose components");
            assertFalse(json.has("details"), path + " must not expose details");
            assertFalse(body.contains("diskSpace"), path + " must not leak diskSpace");
            assertFalse(body.contains("\"db\""), path + " must not leak db component");

            MvcResult customerResult = mockMvc.perform(get(path)
                            .header("Authorization", "Bearer " + customerToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"))
                    .andReturn();
            JsonNode customerJson = objectMapper.readTree(customerResult.getResponse().getContentAsString());
            assertFalse(customerJson.has("components"), path + " must not expose components to CUSTOMER");
            assertFalse(customerJson.has("details"), path + " must not expose details to CUSTOMER");
        }

        MvcResult adminHealth = mockMvc.perform(get("/actuator/health")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andReturn();
        JsonNode adminJson = objectMapper.readTree(adminHealth.getResponse().getContentAsString());
        assertTrue(adminJson.has("components"), "/actuator/health should expose components to ADMIN");
    }

    @Test
    void sensitiveActuatorEndpointsAreDisabledAndDenied() throws Exception {
        for (String path : new String[]{
                "/actuator/env",
                "/actuator/configprops",
                "/actuator/beans",
                "/actuator/heapdump",
                "/actuator/threaddump",
                "/actuator/mappings",
                "/actuator/metrics"
        }) {
            mockMvc.perform(get(path))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get(path)
                            .header("Authorization", "Bearer " + customerToken))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get(path)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    void prometheusAndInfoDenyUnauthenticatedAndCustomerExternalRequests() throws Exception {
        for (String path : new String[]{"/actuator/prometheus", "/actuator/info"}) {
            mockMvc.perform(get(path)
                            .with(req -> {
                                req.setRemoteAddr("8.8.8.8");
                                return req;
                            }))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get(path)
                            .header("Authorization", "Bearer " + customerToken)
                            .with(req -> {
                                req.setRemoteAddr("8.8.8.8");
                                return req;
                            }))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get(path)
                            .header("Authorization", "Bearer " + adminToken)
                            .with(req -> {
                                req.setRemoteAddr("8.8.8.8");
                                return req;
                            }))
                    .andExpect(status().isOk());

            mockMvc.perform(get(path))
                    .andExpect(status().isOk());
        }
    }
}
