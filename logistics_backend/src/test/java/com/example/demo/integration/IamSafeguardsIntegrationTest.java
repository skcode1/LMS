package com.example.demo.integration;

import com.example.demo.entity.SecurityAuditEventType;
import com.example.demo.entity.User;
import com.example.demo.repository.RefreshTokenRepository;
import com.example.demo.repository.SecurityAuditLogRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.security.JwtUtil;
import com.example.demo.security.MfaService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.net.HttpCookie;
import java.time.Instant;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "jwt.active-key-id=v2",
        "jwt.secret=new-active-v2-secret-key-for-testing-minimum-32-chars",
        "jwt.previous-keys=v1:previous-v1-secret-key-for-testing-minimum-32-chars",
        "auth.rate-limit.max-attempts-per-ip=8",
        "auth.rate-limit.window-seconds=60",
        "auth.lockout.max-failed-attempts=3",
        "auth.lockout.duration-minutes=15"
})
class IamSafeguardsIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;
    @Autowired private SecurityAuditLogRepository auditLogRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private MfaService mfaService;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private ObjectMapper objectMapper;

    private String adminToken;

    @BeforeEach
    void setUp() {
        refreshTokenRepository.deleteAll();
        auditLogRepository.deleteAll();
        userRepository.deleteAll();

        userRepository.save(new User(
                "iam-admin@virex.com", passwordEncoder.encode("AdminStrong#2026"), User.Role.ADMIN));
        userRepository.save(new User(
                "iam-op@virex.com", passwordEncoder.encode("OpStrong#2026"), User.Role.OPERATOR));
        adminToken = jwtUtil.generateToken("iam-admin@virex.com", "ADMIN");
    }

    @Test
    void passwordPolicyRejectsWeakCommonAndEmailPasswordsAndAuditsRejection() throws Exception {
        // Short / missing complexity
        mockMvc.perform(post("/api/auth/register")
                        .with(req -> {
                            req.setRemoteAddr("10.10.1.1");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"weak@virex.com\",\"password\":\"short1!\"}"))
                .andExpect(status().isBadRequest());

        // Common blocklisted password
        mockMvc.perform(post("/api/auth/register")
                        .with(req -> {
                            req.setRemoteAddr("10.10.1.1");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"common@virex.com\",\"password\":\"Password123!\"}"))
                .andExpect(status().isBadRequest());

        // Contains email local-part substring
        mockMvc.perform(post("/api/auth/register")
                        .with(req -> {
                            req.setRemoteAddr("10.10.1.1");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice.ops@virex.com\",\"password\":\"MyAlice.Ops#2026\"}"))
                .andExpect(status().isBadRequest());

        // Compliant password succeeds
        mockMvc.perform(post("/api/auth/register")
                        .with(req -> {
                            req.setRemoteAddr("10.10.1.2");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"valid-user@virex.com\",\"password\":\"Str0ng!Logi#99\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"));

        assertTrue(auditLogRepository.findAll().stream()
                .anyMatch(log -> SecurityAuditEventType.PASSWORD_REJECTED == log.getEventType()));
    }

    @Test
    void accountLocksAfterFailedAttemptsAndIpRateLimiterReturns429WithRetryAfter() throws Exception {
        // Failures 1 and 2 return 401; 3rd failure locks account and returns 423 + Retry-After
        for (int attempt = 1; attempt <= 2; attempt++) {
            mockMvc.perform(post("/api/auth/login")
                            .with(req -> {
                                req.setRemoteAddr("10.20.1.10");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"iam-op@virex.com\",\"password\":\"WrongPass#999\"}"))
                    .andExpect(status().isUnauthorized());
        }

        mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.20.1.10");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"iam-op@virex.com\",\"password\":\"WrongPass#999\"}"))
                .andExpect(status().isLocked())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));

        // Even with the right password while locked, user gets 423 Locked
        mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.20.1.11");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"iam-op@virex.com\",\"password\":\"OpStrong#2026\"}"))
                .andExpect(status().isLocked())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));

        // Simulate expired lockout window; successful login unlocks and resets counter
        User lockedUser = userRepository.findByEmail("iam-op@virex.com").orElseThrow();
        lockedUser.setLockedUntil(Instant.now().minusSeconds(5));
        userRepository.save(lockedUser);

        mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.20.1.12");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"iam-op@virex.com\",\"password\":\"OpStrong#2026\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());

        User unlockedUser = userRepository.findByEmail("iam-op@virex.com").orElseThrow();
        assertEquals(0, unlockedUser.getFailedLoginAttempts());
        assertNull(unlockedUser.getLockedUntil());

        // Per-IP rate limiter returns 429 + Retry-After once IP threshold (8) is exceeded
        for (int i = 0; i < 8; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .with(req -> {
                                req.setRemoteAddr("10.30.1.99");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"missing@virex.com\",\"password\":\"WrongPass#999\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.30.1.99");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"missing@virex.com\",\"password\":\"WrongPass#999\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
    }

    @Test
    void totpMfaSetupLoginChallengeRecoveryCodeAndDisableFlow() throws Exception {
        MvcResult loginBeforeMfa = mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.40.1.1");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"iam-op@virex.com\",\"password\":\"OpStrong#2026\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String opAccessToken = objectMapper.readTree(
                loginBeforeMfa.getResponse().getContentAsString()).get("accessToken").asText();

        // 1. Setup MFA
        MvcResult setupRes = mockMvc.perform(post("/api/auth/mfa/setup")
                        .header("Authorization", "Bearer " + opAccessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.secret").isNotEmpty())
                .andExpect(jsonPath("$.otpauthUri").value(containsString("otpauth://totp/")))
                .andReturn();
        String secret = objectMapper.readTree(setupRes.getResponse().getContentAsString()).get("secret").asText();

        // 2. Enable MFA with valid TOTP code -> returns 8 one-time recovery codes
        String totpCode = mfaService.generateCurrentTotpForSecret(secret);
        MvcResult enableRes = mockMvc.perform(post("/api/auth/mfa/enable")
                        .header("Authorization", "Bearer " + opAccessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + totpCode + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.recoveryCodes.length()").value(8))
                .andReturn();
        String firstRecoveryCode = objectMapper.readTree(
                enableRes.getResponse().getContentAsString()).get("recoveryCodes").get(0).asText();

        // 3. Login returns mfaRequired=true + challenge token WITHOUT access token or refresh cookie
        MvcResult mfaLoginRes = mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.40.1.2");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"iam-op@virex.com\",\"password\":\"OpStrong#2026\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(true))
                .andExpect(jsonPath("$.mfaChallengeToken").isNotEmpty())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andReturn();
        assertNull(extractRefreshCookie(mfaLoginRes));

        String challengeToken1 = objectMapper.readTree(
                mfaLoginRes.getResponse().getContentAsString()).get("mfaChallengeToken").asText();

        // mfaChallengeToken must NOT grant access to protected endpoints
        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + challengeToken1))
                .andExpect(status().isUnauthorized());

        // 4. Verify MFA using TOTP code -> issues full access token + HttpOnly refresh cookie
        String liveTotp = mfaService.generateCurrentTotpForSecret(secret);
        MvcResult verifiedRes = mockMvc.perform(post("/api/auth/mfa/verify")
                        .with(req -> {
                            req.setRemoteAddr("10.40.1.2");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mfaChallengeToken\":\"" + challengeToken1 + "\",\"code\":\"" + liveTotp + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.role").value("OPERATOR"))
                .andReturn();
        assertNotNull(extractRefreshCookie(verifiedRes));

        // Challenge token cannot be replayed
        mockMvc.perform(post("/api/auth/mfa/verify")
                        .with(req -> {
                            req.setRemoteAddr("10.40.1.2");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mfaChallengeToken\":\"" + challengeToken1 + "\",\"code\":\"" + liveTotp + "\"}"))
                .andExpect(status().isUnauthorized());

        // 5. Second MFA login consuming a one-time recovery code
        MvcResult mfaLogin2 = mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.40.1.3");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"iam-op@virex.com\",\"password\":\"OpStrong#2026\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String challengeToken2 = objectMapper.readTree(
                mfaLogin2.getResponse().getContentAsString()).get("mfaChallengeToken").asText();

        MvcResult recoveryVerify = mockMvc.perform(post("/api/auth/mfa/verify")
                        .with(req -> {
                            req.setRemoteAddr("10.40.1.3");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mfaChallengeToken\":\"" + challengeToken2 + "\",\"code\":\"" + firstRecoveryCode + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
        String freshOpToken = objectMapper.readTree(
                recoveryVerify.getResponse().getContentAsString()).get("accessToken").asText();

        // Consumed recovery code can no longer be used to disable MFA
        mockMvc.perform(post("/api/auth/mfa/disable")
                        .header("Authorization", "Bearer " + freshOpToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"OpStrong#2026\",\"code\":\"" + firstRecoveryCode + "\"}"))
                .andExpect(status().isUnauthorized());

        // Valid TOTP disables MFA cleanly
        String disableTotp = mfaService.generateCurrentTotpForSecret(secret);
        mockMvc.perform(post("/api/auth/mfa/disable")
                        .header("Authorization", "Bearer " + freshOpToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"OpStrong#2026\",\"code\":\"" + disableTotp + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
    }

    @Test
    void logoutRevokesAccessJtiAndKeyRotationVerifiesPreviousKidAndAdminQueriesAuditLogs() throws Exception {
        // Token signed with previous key v1 succeeds against active v2 key ring
        JwtUtil v1Issuer = new JwtUtil("previous-v1-secret-key-for-testing-minimum-32-chars", "v1", "", 900000L, 300000L);
        String v1OpToken = v1Issuer.generateToken("iam-op@virex.com", "OPERATOR");
        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + v1OpToken))
                .andExpect(status().isOk());

        // Logout revokes access token jti AND refresh cookie
        MvcResult loginRes = mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.50.1.1");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"iam-op@virex.com\",\"password\":\"OpStrong#2026\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String activeJwt = objectMapper.readTree(loginRes.getResponse().getContentAsString()).get("accessToken").asText();
        Cookie refreshCookie = extractRefreshCookie(loginRes);

        mockMvc.perform(post("/api/auth/logout")
                        .header("Authorization", "Bearer " + activeJwt)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(refreshCookie))
                .andExpect(status().isNoContent());

        // Revoked access JWT is rejected immediately with 401 Unauthorized
        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + activeJwt))
                .andExpect(status().isUnauthorized());

        // Non-admin denied on /api/admin/audit-logs; ADMIN retrieves paginated audit events
        mockMvc.perform(get("/api/admin/audit-logs")
                        .header("Authorization", "Bearer " + v1OpToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/audit-logs")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("page", "0")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(2)));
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
