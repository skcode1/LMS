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
        "osrm.fallback.enabled=false"
})
class RouteStrictModeIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    private String token;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();
        userRepository.save(new User("strict-op@virex.com", passwordEncoder.encode("secret123"), User.Role.OPERATOR));
        token = jwtUtil.generateToken("strict-op@virex.com", "OPERATOR");
    }

    @Test
    void returns503ServiceUnavailableWhenOsrmFailsInStrictMode() throws Exception {
        mockMvc.perform(get("/api/routes")
                        .header("Authorization", "Bearer " + token)
                        .param("sourceLng", "80.2707")
                        .param("sourceLat", "13.0827")
                        .param("destLng", "77.5946")
                        .param("destLat", "12.9716"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.error").value("Live OSRM routing is unavailable and fallback is disabled"));
    }
}
