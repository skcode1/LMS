package com.example.demo.integration;

import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import com.example.demo.security.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "osrm.base-url=http://127.0.0.1:1",
        "osrm.connect-timeout-ms=200",
        "osrm.read-timeout-ms=200",
        "osrm.retry.max-attempts=1",
        "osrm.retry.backoff-ms=0",
        "osrm.fallback.enabled=true"
})
class RouteFallbackIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    private String token;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();
        userRepository.save(new User("route-op@virex.com", passwordEncoder.encode("secret123"), User.Role.OPERATOR));
        token = jwtUtil.generateToken("route-op@virex.com", "OPERATOR");
    }

    @Test
    void returnsHaversineFallbackRouteWhenOsrmIsUnreachable() throws Exception {
        mockMvc.perform(get("/api/routes")
                        .header("Authorization", "Bearer " + token)
                        .param("sourceLng", "80.2707")
                        .param("sourceLat", "13.0827")
                        .param("destLng", "77.5946")
                        .param("destLat", "12.9716"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fallback").value(true))
                .andExpect(jsonPath("$.routingSource").value("HAVERSINE_FALLBACK"))
                .andExpect(jsonPath("$.warning", not(emptyOrNullString())))
                .andExpect(jsonPath("$.distanceKm", greaterThan(0.0)))
                .andExpect(jsonPath("$.durationMinutes", greaterThan(0.0)))
                .andExpect(jsonPath("$.coordinates", hasSize(2)));
    }
}
