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
        "app.rate-limit.enabled=true",
        "app.rate-limit.authenticated-requests-per-minute=3",
        "app.rate-limit.anonymous-requests-per-minute=2",
        "app.rate-limit.write-requests-per-minute=2"
})
class ApiThrottlingIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    private String operatorToken;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();
        userRepository.save(new User("throttle-op@virex.com", passwordEncoder.encode("OpStrong#2026"), User.Role.OPERATOR));
        operatorToken = jwtUtil.generateToken("throttle-op@virex.com", "OPERATOR");
    }

    @Test
    void apiRateLimiterEnforcesPerMinuteQuotasAndReturnsRetryAfterHeaders() throws Exception {
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/api/orders")
                            .header("Authorization", "Bearer " + operatorToken))
                    .andExpect(status().isOk())
                    .andExpect(header().string("X-RateLimit-Limit", "3"))
                    .andExpect(header().exists("X-RateLimit-Remaining"));
        }

        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("X-RateLimit-Limit", "3"))
                .andExpect(header().string("X-RateLimit-Remaining", "0"))
                .andExpect(header().exists("Retry-After"));
    }
}
