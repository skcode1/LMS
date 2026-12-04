package com.example.demo.integration;

import com.example.demo.entity.SecurityAuditEventType;
import com.example.demo.entity.User;
import com.example.demo.repository.PasswordHistoryRepository;
import com.example.demo.repository.RefreshTokenRepository;
import com.example.demo.repository.SecurityAuditLogRepository;
import com.example.demo.repository.UserMfaRecoveryCodeRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.security.MfaService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.net.HttpCookie;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
        "auth.rate-limit.max-attempts-per-ip=20",
        "auth.rate-limit.max-attempts-per-email=20",
        "auth.lockout.max-failed-attempts=5",
        "auth.lockout.duration-minutes=15",
        "app.security.password-max-age-days=90",
        "app.security.customer-password-max-age-days=90",
        "app.security.mfa-encryption-key=test-aes-256-mfa-encryption-key-material"
})
class IamEnterpriseHardeningIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;
    @Autowired private PasswordHistoryRepository passwordHistoryRepository;
    @Autowired private UserMfaRecoveryCodeRepository recoveryCodeRepository;
    @Autowired private SecurityAuditLogRepository auditLogRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private MfaService mfaService;
    @Autowired private ObjectMapper objectMapper;

    private User adminUser;
    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        recoveryCodeRepository.deleteAll();
        passwordHistoryRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        auditLogRepository.deleteAll();
        userRepository.deleteAll();

        adminUser = new User("ent-admin@logi.test", passwordEncoder.encode("Adm!nPass#2026"), User.Role.ADMIN);
        adminUser.setPasswordChangedAt(Instant.now());
        adminUser = userRepository.save(adminUser);

        MvcResult adminLogin = mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.90.0.1");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ent-admin@logi.test\",\"password\":\"Adm!nPass#2026\",\"expectedRole\":\"ADMIN\"}"))
                .andExpect(status().isOk())
                .andReturn();
        adminToken = objectMapper.readTree(adminLogin.getResponse().getContentAsString()).get("accessToken").asText();
    }

    @Test
    void refreshReplayRevokesFamilyAndTokenVersionWhileAdminRevokeSessionsInvalidatesAccessToken() throws Exception {
        User op = new User("ent-op@logi.test", passwordEncoder.encode("Op!Pass#2026A"), User.Role.OPERATOR);
        op = userRepository.save(op);

        MvcResult loginRes = mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.90.1.1");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ent-op@logi.test\",\"password\":\"Op!Pass#2026A\",\"expectedRole\":\"OPERATOR\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("SameSite=Strict")))
                .andReturn();

        Cookie cookie1 = extractRefreshCookie(loginRes);
        String access1 = objectMapper.readTree(loginRes.getResponse().getContentAsString()).get("accessToken").asText();
        assertNotNull(cookie1);

        // Rotate refresh cookie
        MvcResult refreshRes = mockMvc.perform(post("/api/auth/refresh")
                        .with(req -> {
                            req.setRemoteAddr("10.90.1.1");
                            return req;
                        })
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(cookie1))
                .andExpect(status().isOk())
                .andReturn();
        Cookie cookie2 = extractRefreshCookie(refreshRes);
        String access2 = objectMapper.readTree(refreshRes.getResponse().getContentAsString()).get("accessToken").asText();

        // Replay revoked cookie1 -> revokes family, bumps tokenVersion, audits REFRESH_TOKEN_REUSE_DETECTED
        mockMvc.perform(post("/api/auth/refresh")
                        .with(req -> {
                            req.setRemoteAddr("10.90.1.2");
                            return req;
                        })
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(cookie1))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/refresh")
                        .with(req -> {
                            req.setRemoteAddr("10.90.1.2");
                            return req;
                        })
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(cookie2))
                .andExpect(status().isUnauthorized());

        // Bumped tokenVersion invalidates access2 immediately
        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + access2))
                .andExpect(status().isUnauthorized());

        assertTrue(auditLogRepository.findAll().stream()
                .anyMatch(l -> SecurityAuditEventType.REFRESH_TOKEN_REUSE_DETECTED == l.getEventType()));

        // Fresh login, then Admin revokes sessions -> tokenVersion++ invalidates fresh JWT
        MvcResult relogin = mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.90.1.3");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ent-op@logi.test\",\"password\":\"Op!Pass#2026A\",\"expectedRole\":\"OPERATOR\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String freshAccess = objectMapper.readTree(relogin.getResponse().getContentAsString()).get("accessToken").asText();

        mockMvc.perform(post("/api/admin/users/" + op.getId() + "/revoke-sessions")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + freshAccess))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + access1))
                .andExpect(status().isUnauthorized());

        assertTrue(auditLogRepository.findAll().stream()
                .anyMatch(l -> SecurityAuditEventType.ADMIN_SESSIONS_REVOKED == l.getEventType()));
    }

    @Test
    void fiveFailuresIncludingCrossPortalTriggersLockoutAndAdminUnlockRestoresLogin() throws Exception {
        User cust = new User("lock-cust@acme.org", passwordEncoder.encode("Cust!Pass#2026"), User.Role.CUSTOMER);
        cust = userRepository.save(cust);

        // 3 wrong password attempts + 1 cross-portal Admin attempt = 4 failures (< 5)
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .with(req -> {
                                req.setRemoteAddr("10.90.2.1");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"lock-cust@acme.org\",\"password\":\"Wrong!Pass#9\",\"expectedRole\":\"CUSTOMER\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.90.2.1");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"lock-cust@acme.org\",\"password\":\"Cust!Pass#2026\",\"expectedRole\":\"ADMIN\"}"))
                .andExpect(status().isUnauthorized());

        // 5th failure (cross-portal attempt) -> 423 Locked + ACCOUNT_LOCKED
        mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.90.2.1");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"lock-cust@acme.org\",\"password\":\"Cust!Pass#2026\",\"expectedRole\":\"OPERATOR\"}"))
                .andExpect(status().isLocked())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));

        assertTrue(auditLogRepository.findAll().stream()
                .anyMatch(l -> SecurityAuditEventType.ACCOUNT_LOCKED == l.getEventType()));

        // Admin manually unlocks account -> 204 + ADMIN_ACCOUNT_UNLOCKED
        mockMvc.perform(post("/api/admin/users/" + cust.getId() + "/unlock")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.90.2.2");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"lock-cust@acme.org\",\"password\":\"Cust!Pass#2026\",\"expectedRole\":\"CUSTOMER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"));

        assertTrue(auditLogRepository.findAll().stream()
                .anyMatch(l -> SecurityAuditEventType.ADMIN_ACCOUNT_UNLOCKED == l.getEventType()));
    }

    @Test
    void mfaEncryptsSecretStoresRecoveryTableAndRevokesSessionsOnDisable() throws Exception {
        User op = userRepository.save(new User(
                "mfa-op@acme.org", passwordEncoder.encode("Op!Strong#2026"), User.Role.OPERATOR));

        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.90.3.1");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"mfa-op@acme.org\",\"password\":\"Op!Strong#2026\",\"expectedRole\":\"OPERATOR\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(login.getResponse().getContentAsString()).get("accessToken").asText();

        MvcResult setupRes = mockMvc.perform(post("/api/auth/mfa/setup")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.otpauthUri").value(containsString("otpauth://totp/VIREX-LOGI:")))
                .andReturn();
        String plainSecret = objectMapper.readTree(setupRes.getResponse().getContentAsString()).get("secret").asText();

        User persistedAfterSetup = userRepository.findById(op.getId()).orElseThrow();
        assertNotNull(persistedAfterSetup.getMfaSecret());
        assertTrue(persistedAfterSetup.getMfaSecret().startsWith("enc:v1:"));
        assertNotEquals(plainSecret, persistedAfterSetup.getMfaSecret());

        String code = mfaService.generateCurrentTotpForSecret(plainSecret);
        MvcResult enableRes = mockMvc.perform(post("/api/auth/mfa/enable")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.recoveryCodes.length()").value(8))
                .andReturn();
        String recovery1 = objectMapper.readTree(
                enableRes.getResponse().getContentAsString()).get("recoveryCodes").get(0).asText();

        mockMvc.perform(get("/api/auth/mfa/status")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.remainingRecoveryCodes").value(8));

        // 2-step portal login with recovery code
        MvcResult challengeRes = mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.90.3.2");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"mfa-op@acme.org\",\"password\":\"Op!Strong#2026\",\"expectedRole\":\"OPERATOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(true))
                .andReturn();
        String challengeJwt = objectMapper.readTree(
                challengeRes.getResponse().getContentAsString()).get("mfaChallengeToken").asText();

        MvcResult verifiedRes = mockMvc.perform(post("/api/auth/mfa/verify")
                        .with(req -> {
                            req.setRemoteAddr("10.90.3.2");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mfaChallengeToken\":\"" + challengeJwt + "\",\"code\":\"" + recovery1 + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
        String postVerifyToken = objectMapper.readTree(
                verifiedRes.getResponse().getContentAsString()).get("accessToken").asText();

        mockMvc.perform(get("/api/auth/mfa/status")
                        .header("Authorization", "Bearer " + postVerifyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.remainingRecoveryCodes").value(7));

        // Disable MFA revokes active sessions cleanly
        String disableTotp = mfaService.generateCurrentTotpForSecret(persistedAfterSetup.getMfaSecret());
        mockMvc.perform(post("/api/auth/mfa/disable")
                        .header("Authorization", "Bearer " + postVerifyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"Op!Strong#2026\",\"code\":\"" + disableTotp + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));

        // Old token is now rejected due to JTI revocation and tokenVersion bump
        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + postVerifyToken))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());

        assertTrue(auditLogRepository.findAll().stream()
                .anyMatch(l -> SecurityAuditEventType.MFA_ENABLED == l.getEventType()));
        assertTrue(auditLogRepository.findAll().stream()
                .anyMatch(l -> SecurityAuditEventType.MFA_DISABLED == l.getEventType()));
    }

    @Test
    void passwordExpiryForcesRotationPasswordHistoryBlocksLastFiveAndAdminAuditLogsFilterWorks() throws Exception {
        // Admin provisions OPERATOR -> mustChangePassword = true; role=CUSTOMER -> 400
        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"cust-disallow@acme.org\",\"password\":\"Temp!Op#2026A\",\"role\":\"CUSTOMER\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(containsString("INVALID_PROVISIONING_ROLE")));

        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"rot-op@acme.org\",\"password\":\"Temp!Pass#2026A\",\"role\":\"OPERATOR\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mustChangePassword").value(true));

        // Reject domain substring in password
        mockMvc.perform(post("/api/auth/register")
                        .with(req -> {
                            req.setRemoteAddr("10.90.4.1");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@northstar.io\",\"password\":\"Northstar#2026!\"}"))
                .andExpect(status().isBadRequest());

        // Login with provisioned OPERATOR (mustChangePassword=true) -> restricted token only
        MvcResult expiredLogin = mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.90.4.2");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"rot-op@acme.org\",\"password\":\"Temp!Pass#2026A\",\"expectedRole\":\"OPERATOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passwordExpired").value(true))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
        assertNull(extractRefreshCookie(expiredLogin));
        String restrictedToken = objectMapper.readTree(
                expiredLogin.getResponse().getContentAsString()).get("accessToken").asText();

        // Restricted token is blocked from operational endpoints (403 PASSWORD_EXPIRED)
        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + restrictedToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_EXPIRED"));

        // Rotate password 5 times to test 5-password history limit, then verify login succeeds normally
        String current = "Temp!Pass#2026A";
        String[] rotations = {
                "Cycle#1Pass!26",
                "Cycle#2Pass!26",
                "Cycle#3Pass!26",
                "Cycle#4Pass!26",
                "Cycle#5Pass!26"
        };

        // First rotation using restrictedToken -> clears mustChangePassword & revokes restrictedToken
        mockMvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer " + restrictedToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + rotations[0] + "\"}"))
                .andExpect(status().isNoContent());

        // Restricted token is now revoked
        mockMvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer " + restrictedToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + rotations[0] + "\",\"newPassword\":\"Another!Pass#99\"}"))
                .andExpect(status().isUnauthorized());

        current = rotations[0];
        for (int i = 1; i < rotations.length; i++) {
            String token = loginAndGetToken("rot-op@acme.org", current, "OPERATOR", "10.90.4." + (10 + i));
            mockMvc.perform(post("/api/auth/change-password")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + rotations[i] + "\"}"))
                    .andExpect(status().isNoContent());
            current = rotations[i];
        }

        // Attempting to reuse any of the last 5 passwords fails with 400
        String activeOpToken = loginAndGetToken("rot-op@acme.org", current, "OPERATOR", "10.90.4.30");
        mockMvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer " + activeOpToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + rotations[1] + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(containsString("last 5 passwords")));

        // Simulated 91-day old password triggers passwordExpired=true again
        User agedUser = userRepository.findByEmail("rot-op@acme.org").orElseThrow();
        agedUser.setPasswordChangedAt(Instant.now().minus(91, ChronoUnit.DAYS));
        userRepository.save(agedUser);

        mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("10.90.4.31");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"rot-op@acme.org\",\"password\":\"" + current + "\",\"expectedRole\":\"OPERATOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passwordExpired").value(true));

        // Admin audit query with filters returns matching PASSWORD_EXPIRED / ADMIN_USER_PROVISIONED entries
        mockMvc.perform(get("/api/admin/audit-logs")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("eventType", "ADMIN_USER_PROVISIONED")
                        .param("actorEmail", "ent-admin@logi.test")
                        .param("outcome", "SUCCESS")
                        .param("from", Instant.now().minus(1, ChronoUnit.HOURS).toString())
                        .param("to", Instant.now().plus(1, ChronoUnit.HOURS).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(1)));
    }

    private String loginAndGetToken(String email, String password, String portal, String ip) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr(ip);
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\",\"expectedRole\":\"" + portal + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passwordExpired").value(false))
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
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
