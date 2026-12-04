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
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureObservability
@ActiveProfiles("test")
class AuthPrivilegeEscalationIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private ObjectMapper objectMapper;

    private String adminToken;
    private String operatorToken;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();
        userRepository.save(new User("sec-admin@virex.com", passwordEncoder.encode("secret123"), User.Role.ADMIN));
        userRepository.save(new User("sec-op@virex.com", passwordEncoder.encode("secret123"), User.Role.OPERATOR));
        adminToken = jwtUtil.generateToken("sec-admin@virex.com", "ADMIN");
        operatorToken = jwtUtil.generateToken("sec-op@virex.com", "OPERATOR");
    }

    @Test
    void publicRegisterIgnoresAdminAndOperatorRolesAndEnforcesCustomerRbac() throws Exception {
        MvcResult adminAttempt = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"Attacker-Admin@virex.com\",\"password\":\"VirexSec#2026\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andReturn();

        JsonNode adminAttemptBody = objectMapper.readTree(adminAttempt.getResponse().getContentAsString());
        String selfRegisteredToken = adminAttemptBody.get("token").asText();
        assertEquals("CUSTOMER", jwtUtil.extractRole(selfRegisteredToken));

        User persisted = userRepository.findByEmail("attacker-admin@virex.com").orElseThrow();
        assertEquals(User.Role.CUSTOMER, persisted.getRole());

        MvcResult operatorAttempt = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"attacker-op@virex.com\",\"password\":\"VirexSec#2026\",\"role\":\"OPERATOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andReturn();
        assertEquals("CUSTOMER", jwtUtil.extractRole(
                objectMapper.readTree(operatorAttempt.getResponse().getContentAsString()).get("token").asText()));

        User persistedOp = userRepository.findByEmail("attacker-op@virex.com").orElseThrow();
        assertEquals(User.Role.CUSTOMER, persistedOp.getRole());

        // Self-registered CUSTOMER token must be denied on admin provisioning, prometheus (external), and operator endpoints
        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + selfRegisteredToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"escalated@virex.com\",\"password\":\"secret123\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/actuator/prometheus")
                        .header("Authorization", "Bearer " + selfRegisteredToken)
                        .with(req -> {
                            req.setRemoteAddr("8.8.8.8");
                            return req;
                        }))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/shipments")
                        .header("Authorization", "Bearer " + selfRegisteredToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shipmentCode\":\"SHP-ESC-1\",\"origin\":\"Delhi\",\"destination\":\"Mumbai\",\"vehicleCode\":\"TRUCK-001\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminProvisioningRequiresAdminRoleAndValidatesRoles() throws Exception {
        String payload = "{\"email\":\"new-op@virex.com\",\"password\":\"VirexSec#2026\",\"role\":\"OPERATOR\"}";

        // Unauthenticated -> 403
        mockMvc.perform(post("/api/admin/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());

        // OPERATOR -> 403
        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + operatorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());

        // ADMIN provisions OPERATOR -> 201 Created
        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("new-op@virex.com"))
                .andExpect(jsonPath("$.role").value("OPERATOR"));

        User createdOp = userRepository.findByEmail("new-op@virex.com").orElseThrow();
        assertEquals(User.Role.OPERATOR, createdOp.getRole());

        // ADMIN provisions ADMIN -> 201 Created
        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new-admin@virex.com\",\"password\":\"VirexSec#2026\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("ADMIN"));

        // Invalid role enum -> 400 Bad Request
        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"bad@virex.com\",\"password\":\"VirexSec#2026\",\"role\":\"SUPERUSER\"}"))
                .andExpect(status().isBadRequest());
    }
}
