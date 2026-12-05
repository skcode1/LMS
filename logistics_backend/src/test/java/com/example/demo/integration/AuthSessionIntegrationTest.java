package com.example.demo.integration;

import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import com.example.demo.security.JwtUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.net.HttpCookie;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthSessionIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();
        userRepository.save(new User("session-op@virex.com", passwordEncoder.encode("secret123"), User.Role.OPERATOR));
    }

    @Test
    void cookieLoginRefreshRotationReplayDetectionAndLogoutFlow() throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"session-op@virex.com\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("lms_refresh_token="),
                        containsString("HttpOnly"),
                        containsString("SameSite=Strict"),
                        containsString("Path=/api/auth")
                )))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.expiresInMs").value(900000))
                .andExpect(jsonPath("$.email").value("session-op@virex.com"))
                .andExpect(jsonPath("$.role").value("OPERATOR"))
                .andExpect(jsonPath("$.user.email").value("session-op@virex.com"))
                .andExpect(jsonPath("$.user.role").value("OPERATOR"))
                .andExpect(jsonPath("$.user.mfaEnabled").value(false))
                .andExpect(jsonPath("$.user.mustChangePassword").value(false))
                .andReturn();

        Cookie refreshCookie1 = extractRefreshCookie(loginResult);
        assertNotNull(refreshCookie1);

        // Missing anti-CSRF header must fail with 403
        mockMvc.perform(post("/api/auth/refresh")
                        .cookie(refreshCookie1))
                .andExpect(status().isForbidden());

        // Cross-site Origin must fail with 403
        mockMvc.perform(post("/api/auth/refresh")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .header("Origin", "https://evil.example")
                        .cookie(refreshCookie1))
                .andExpect(status().isForbidden());

        // Valid refresh rotates cookie and returns new access token
        MvcResult refreshResult = mockMvc.perform(post("/api/auth/refresh")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .header("Origin", "http://localhost:5173")
                        .cookie(refreshCookie1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.role").value("OPERATOR"))
                .andReturn();

        Cookie refreshCookie2 = extractRefreshCookie(refreshResult);
        assertNotNull(refreshCookie2);
        assertNotEquals(refreshCookie1.getValue(), refreshCookie2.getValue());

        JsonNode refreshBody = objectMapper.readTree(refreshResult.getResponse().getContentAsString());
        String refreshedAccessToken = refreshBody.get("accessToken").asText();

        // Refreshed short-lived access token works against /api/auth/me and protected APIs + emits security headers
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + refreshedAccessToken))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().string("Permissions-Policy", "camera=(), microphone=(), geolocation=(self)"))
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")))
                .andExpect(jsonPath("$.email").value("session-op@virex.com"))
                .andExpect(jsonPath("$.role").value("OPERATOR"))
                .andExpect(jsonPath("$.mfaEnabled").value(false))
                .andExpect(jsonPath("$.mustChangePassword").value(false));

        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + refreshedAccessToken))
                .andExpect(status().isOk());

        // Replaying the old rotated refresh cookie triggers family revocation and clears cookie
        mockMvc.perform(post("/api/auth/refresh")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(refreshCookie1))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));

        // Subsequent use of the newer cookie in the compromised family also fails (401)
        mockMvc.perform(post("/api/auth/refresh")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(refreshCookie2))
                .andExpect(status().isUnauthorized());

        // Re-login and verify logout revokes both refresh cookie and active access token jti
        MvcResult relogin = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"session-op@virex.com\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andReturn();
        Cookie activeCookie = extractRefreshCookie(relogin);
        String activeJwt = objectMapper.readTree(
                relogin.getResponse().getContentAsString()).get("accessToken").asText();

        mockMvc.perform(post("/api/auth/logout")
                        .header("Authorization", "Bearer " + activeJwt)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(activeCookie))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));

        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + activeJwt))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + activeJwt))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/refresh")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(activeCookie))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredAccessTokenReturns401ForSilentRefreshHandling() throws Exception {
        JwtUtil expiredGenerator = new JwtUtil("test-secret-key-for-testing-only-minimum-32-chars-long", -1000L);
        String expiredJwt = expiredGenerator.generateToken("session-op@virex.com", "OPERATOR");

        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + expiredJwt))
                .andExpect(status().isUnauthorized());
    }

    private Cookie extractRefreshCookie(MvcResult result) {
        List<String> setCookies = result.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
        for (String header : setCookies) {
            for (HttpCookie parsed : HttpCookie.parse(header)) {
                if ("lms_refresh_token".equals(parsed.getName())) {
                    return new Cookie(parsed.getName(), parsed.getValue());
                }
            }
        }
        return null;
    }
}
