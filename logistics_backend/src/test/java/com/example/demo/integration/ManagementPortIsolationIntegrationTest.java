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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureObservability
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "server.port=0",
        "management.server.port=0",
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
class ManagementPortIsolationIntegrationTest {

    @LocalServerPort private int publicPort;
    @LocalManagementPort private int managementPort;

    @Autowired private TestRestTemplate restTemplate;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private ObjectMapper objectMapper;

    private String adminToken;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();
        userRepository.save(new User("mgmt-admin@virex.com", passwordEncoder.encode("secret123"), User.Role.ADMIN));
        adminToken = jwtUtil.generateToken("mgmt-admin@virex.com", "ADMIN");
    }

    @Test
    void actuatorAndSwaggerAreInaccessibleOnPublicPort() {
        assertNotEquals(publicPort, managementPort, "Management server must bind on a separate port");

        for (String path : new String[]{
                "/actuator/health",
                "/actuator/health/liveness",
                "/actuator/prometheus",
                "/actuator/env",
                "/actuator/configprops",
                "/actuator/beans",
                "/swagger-ui/index.html",
                "/v3/api-docs",
                "/swagger-resources/configuration/ui"
        }) {
            ResponseEntity<String> anon = restTemplate.getForEntity(
                    "http://localhost:" + publicPort + path, String.class);
            assertTrue(anon.getStatusCode() == HttpStatus.FORBIDDEN || anon.getStatusCode() == HttpStatus.NOT_FOUND,
                    "Expected 403/404 on public port for " + path + ", got " + anon.getStatusCode());

            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(adminToken);
            ResponseEntity<String> adminResp = restTemplate.exchange(
                    "http://localhost:" + publicPort + path,
                    HttpMethod.GET,
                    new HttpEntity<>(headers),
                    String.class);
            assertTrue(adminResp.getStatusCode() == HttpStatus.FORBIDDEN || adminResp.getStatusCode() == HttpStatus.NOT_FOUND,
                    "Expected 403/404 on public port (ADMIN) for " + path + ", got " + adminResp.getStatusCode());
        }
    }

    @Test
    void managementPortServesMinimalHealthAndPrometheusWhileBlockingSensitiveEndpoints() throws Exception {
        ResponseEntity<String> health = restTemplate.getForEntity(
                "http://localhost:" + managementPort + "/actuator/health", String.class);
        assertEquals(HttpStatus.OK, health.getStatusCode());
        JsonNode healthJson = objectMapper.readTree(health.getBody());
        assertEquals("UP", healthJson.get("status").asText());
        assertFalse(healthJson.has("components"));
        assertFalse(healthJson.has("details"));

        HttpHeaders adminHeaders = new HttpHeaders();
        adminHeaders.setBearerAuth(adminToken);
        ResponseEntity<String> adminHealth = restTemplate.exchange(
                "http://localhost:" + managementPort + "/actuator/health",
                HttpMethod.GET,
                new HttpEntity<>(adminHeaders),
                String.class);
        assertEquals(HttpStatus.OK, adminHealth.getStatusCode());
        JsonNode adminHealthJson = objectMapper.readTree(adminHealth.getBody());
        assertEquals("UP", adminHealthJson.get("status").asText());
        assertTrue(adminHealthJson.has("components"), "ADMIN should see health components on management port");

        ResponseEntity<String> liveness = restTemplate.getForEntity(
                "http://localhost:" + managementPort + "/actuator/health/liveness", String.class);
        assertEquals(HttpStatus.OK, liveness.getStatusCode());
        assertEquals("UP", objectMapper.readTree(liveness.getBody()).get("status").asText());

        ResponseEntity<String> prometheus = restTemplate.getForEntity(
                "http://localhost:" + managementPort + "/actuator/prometheus", String.class);
        assertEquals(HttpStatus.OK, prometheus.getStatusCode());
        assertTrue(prometheus.getBody() != null && prometheus.getBody().contains("jvm_"));

        for (String sensitivePath : new String[]{
                "/actuator/env",
                "/actuator/configprops",
                "/actuator/beans"
        }) {
            ResponseEntity<String> resp = restTemplate.getForEntity(
                    "http://localhost:" + managementPort + sensitivePath, String.class);
            assertTrue(resp.getStatusCode() == HttpStatus.NOT_FOUND || resp.getStatusCode() == HttpStatus.FORBIDDEN,
                    "Expected 404/403 on management port for " + sensitivePath + ", got " + resp.getStatusCode());
        }
    }
}
