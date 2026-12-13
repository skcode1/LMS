package com.example.demo.controller;

import com.example.demo.config.SecurityConfig;
import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.RegisterRequest;
import com.example.demo.entity.SecurityAuditEventType;
import com.example.demo.entity.User;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.repository.LocationRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.PasswordHistoryRepository;
import com.example.demo.repository.RefreshTokenRepository;
import com.example.demo.repository.SecurityAuditLogRepository;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.repository.TelemetryEventRepository;
import com.example.demo.repository.UserMfaRecoveryCodeRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.security.AppSecurityProperties;
import com.example.demo.security.AuthCookieService;
import com.example.demo.security.CustomUserDetails;
import com.example.demo.security.JwtProperties;
import com.example.demo.security.JwtUtil;
import com.example.demo.security.LoginProtectionService;
import com.example.demo.security.MfaService;
import com.example.demo.security.PasswordPolicyValidator;
import com.example.demo.security.RefreshTokenService;
import com.example.demo.security.SecurityAuditService;
import com.example.demo.security.TokenRevocationService;
import com.example.demo.security.UserDetailsServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManagerFactory;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(value = AuthController.class,
    excludeAutoConfiguration = {
        org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration.class,
        org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration.class,
        org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration.class
    })
@ActiveProfiles("test")
@Import({JwtProperties.class, AppSecurityProperties.class, AuthCookieService.class, SecurityConfig.class})
class AuthControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @MockBean private AuthenticationManager authenticationManager;
    @MockBean private UserDetailsServiceImpl userDetailsService;
    @MockBean private JwtUtil jwtUtil;
    @MockBean private RefreshTokenService refreshTokenService;
    @MockBean private TokenRevocationService tokenRevocationService;
    @MockBean private LoginProtectionService loginProtectionService;
    @MockBean private PasswordPolicyValidator passwordPolicyValidator;
    @MockBean private MfaService mfaService;
    @MockBean private SecurityAuditService auditService;
    @MockBean private UserRepository userRepository;
    @MockBean private PasswordHistoryRepository passwordHistoryRepository;
    @MockBean private UserMfaRecoveryCodeRepository userMfaRecoveryCodeRepository;
    @MockBean private RefreshTokenRepository refreshTokenRepository;
    @MockBean private SecurityAuditLogRepository securityAuditLogRepository;
    @MockBean private PasswordEncoder passwordEncoder;
    @MockBean private ShipmentRepository shipmentRepository;
    @MockBean private OrderRepository orderRepository;
    @MockBean private InventoryItemRepository inventoryRepository;
    @MockBean private VehicleRepository vehicleRepository;
    @MockBean private LocationRepository locationRepository;
    @MockBean private TelemetryEventRepository telemetryRepository;
    @MockBean private StringRedisTemplate stringRedisTemplate;
    @MockBean private EntityManagerFactory entityManagerFactory;
    @MockBean private PlatformTransactionManager transactionManager;

    @Test
    void login_success_setsHttpOnlyRefreshCookieAndReturnsAccessToken() throws Exception {
        User user = new User("a@b.com", "pass", User.Role.ADMIN);
        user.setId(7L);
        UserDetails ud = new CustomUserDetails(user);
        when(userRepository.findByEmail("a@b.com")).thenReturn(Optional.of(user));
        when(userDetailsService.loadUserByUsername("a@b.com")).thenReturn(ud);
        when(jwtUtil.generateToken("a@b.com", "ADMIN", 0)).thenReturn("token-123");
        when(refreshTokenService.issueNewSession(eq(7L), eq("a@b.com"), any(), any())).thenReturn(
                new RefreshTokenService.IssuedRefreshToken("refresh-raw-1", "hash-1", "fam-1", Instant.now().plusSeconds(3600)));

        LoginRequest req = new LoginRequest();
        req.setEmail("a@b.com");
        req.setPassword("VirexPass#2026");

        mockMvc.perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                    containsString("lms_refresh_token=refresh-raw-1"),
                    containsString("HttpOnly"),
                    containsString("Path=/api/auth"),
                    containsString("SameSite=Strict")
            )))
            .andExpect(jsonPath("$.token").value("token-123"))
            .andExpect(jsonPath("$.accessToken").value("token-123"))
            .andExpect(jsonPath("$.email").value("a@b.com"))
            .andExpect(jsonPath("$.role").value("ADMIN"));
    }

    @Test
    void login_crossPortalMismatch_returnsUnauthorizedRecordsAuditAndBlocksMfaChallenge() throws Exception {
        User user = new User("op@virex.com", "pass", User.Role.OPERATOR);
        user.setId(8L);
        user.setMfaEnabled(true);
        UserDetails ud = new CustomUserDetails(user);
        when(userRepository.findByEmail("op@virex.com")).thenReturn(Optional.of(user));
        when(userDetailsService.loadUserByUsername("op@virex.com")).thenReturn(ud);

        LoginRequest req = new LoginRequest();
        req.setEmail("op@virex.com");
        req.setPassword("VirexPass#2026");
        req.setExpectedRole(User.Role.ADMIN);

        mockMvc.perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.error").value("Invalid credentials or selected portal"));

        verify(auditService).record(
                eq(SecurityAuditEventType.PORTAL_ROLE_MISMATCH),
                eq("op@virex.com"),
                eq("op@virex.com"),
                eq("OPERATOR"),
                eq("ADMIN"),
                any(),
                any(),
                eq("FAILURE"),
                anyString(),
                contains("Expected portal role=ADMIN, actual role=OPERATOR")
        );
        verify(loginProtectionService).recordFailedLogin(eq("op@virex.com"), any(), any(), eq("LOGIN_FAILED"));
        verify(jwtUtil, never()).generateMfaChallengeToken(any());
        verify(jwtUtil, never()).generateToken(any(), any());
    }

    @Test
    void login_invalidExpectedRoleEnum_returnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"a@b.com\",\"password\":\"VirexPass#2026\",\"expectedRole\":\"SUPERUSER\"}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void register_success_alwaysAssignsCustomerAndSetsRefreshCookie() throws Exception {
        when(userRepository.existsByEmail("a@b.com")).thenReturn(false);
        when(passwordEncoder.encode("VirexPass#2026")).thenReturn("encoded");
        User saved = new User("a@b.com", "encoded", User.Role.CUSTOMER);
        saved.setId(1L);
        when(userRepository.save(any(User.class))).thenReturn(saved);
        when(jwtUtil.generateToken("a@b.com", "CUSTOMER", 0)).thenReturn("token-reg");
        when(refreshTokenService.issueNewSession(eq(1L), eq("a@b.com"), any(), any())).thenReturn(
                new RefreshTokenService.IssuedRefreshToken("refresh-reg-1", "hash-reg", "fam-reg", Instant.now().plusSeconds(3600)));

        RegisterRequest req = new RegisterRequest();
        req.setEmail("A@B.com");
        req.setPassword("VirexPass#2026");

        mockMvc.perform(post("/api/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                    containsString("lms_refresh_token=refresh-reg-1"),
                    containsString("HttpOnly"),
                    containsString("SameSite=Strict")
            )))
            .andExpect(jsonPath("$.token").value("token-reg"))
            .andExpect(jsonPath("$.accessToken").value("token-reg"))
            .andExpect(jsonPath("$.role").value("CUSTOMER"));

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        assertEquals("a@b.com", userCaptor.getValue().getEmail());
        assertEquals(User.Role.CUSTOMER, userCaptor.getValue().getRole());
    }

    @Test
    void register_ignoresCallerSuppliedAdminRoleInJson() throws Exception {
        when(userRepository.existsByEmail("hacker@virex.com")).thenReturn(false);
        when(passwordEncoder.encode("VirexPass#2026")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(9L);
            return u;
        });
        when(jwtUtil.generateToken("hacker@virex.com", "CUSTOMER", 0)).thenReturn("cust-token");
        when(refreshTokenService.issueNewSession(eq(9L), eq("hacker@virex.com"), any(), any())).thenReturn(
                new RefreshTokenService.IssuedRefreshToken("refresh-hack", "hash-hack", "fam-hack", Instant.now().plusSeconds(3600)));

        mockMvc.perform(post("/api/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"hacker@virex.com\",\"password\":\"VirexPass#2026\",\"role\":\"ADMIN\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.role").value("CUSTOMER"));

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        assertEquals(User.Role.CUSTOMER, userCaptor.getValue().getRole());
    }

    @Test
    void register_weakPasswordPolicyRejected() throws Exception {
        when(userRepository.existsByEmail("weak@virex.com")).thenReturn(false);
        doThrow(new PasswordPolicyValidator.PasswordPolicyException("Password must be between 12 and 128 characters long"))
                .when(passwordPolicyValidator).validate(eq("short"), eq("weak@virex.com"), any(), any());

        mockMvc.perform(post("/api/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"weak@virex.com\",\"password\":\"short\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("Password must be between 12 and 128 characters long"));
    }

    @Test
    void register_duplicateEmail_throws() throws Exception {
        when(userRepository.existsByEmail("a@b.com")).thenReturn(true);
        RegisterRequest req = new RegisterRequest();
        req.setEmail("a@b.com");
        req.setPassword("VirexPass#2026");

        mockMvc.perform(post("/api/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isBadRequest());
    }

    @Test
    void refresh_withValidCookieAndCsrfHeader_rotatesCookieAndReturnsNewAccessToken() throws Exception {
        CustomUserDetails details = new CustomUserDetails(new User("a@b.com", "pass", User.Role.OPERATOR));
        when(refreshTokenService.rotate(eq("old-cookie"), any(), any())).thenReturn(
                new RefreshTokenService.RotationResult(
                        5L,
                        "a@b.com",
                        new RefreshTokenService.IssuedRefreshToken("new-cookie", "new-hash", "fam-5", Instant.now().plusSeconds(3600))
                ));
        when(userDetailsService.loadUserByUsername("a@b.com")).thenReturn(details);
        when(jwtUtil.generateToken("a@b.com", "OPERATOR", 0)).thenReturn("refreshed-token");

        mockMvc.perform(post("/api/auth/refresh")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Origin", "http://localhost:5173")
                .cookie(new Cookie("lms_refresh_token", "old-cookie")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("lms_refresh_token=new-cookie"),
                        containsString("HttpOnly"),
                        containsString("SameSite=Strict")
                )))
                .andExpect(jsonPath("$.accessToken").value("refreshed-token"))
                .andExpect(jsonPath("$.role").value("OPERATOR"));
    }

    @Test
    void refresh_withoutCsrfHeaderOrDisallowedOrigin_rejectedWithForbidden() throws Exception {
        mockMvc.perform(post("/api/auth/refresh")
                .cookie(new Cookie("lms_refresh_token", "old-cookie")))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/auth/refresh")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Origin", "https://evil.attacker")
                .cookie(new Cookie("lms_refresh_token", "old-cookie")))
                .andExpect(status().isForbidden());
    }

    @Test
    void refresh_withMissingOrReplayedCookie_returnsUnauthorizedAndClearsCookie() throws Exception {
        mockMvc.perform(post("/api/auth/refresh")
                .header("X-Requested-With", "XMLHttpRequest"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));

        when(refreshTokenService.rotate(eq("replayed"), any(), any())).thenThrow(
                new RefreshTokenService.RefreshTokenException("Refresh token reuse detected"));

        mockMvc.perform(post("/api/auth/refresh")
                .header("X-Requested-With", "XMLHttpRequest")
                .cookie(new Cookie("lms_refresh_token", "replayed")))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
    }

    @Test
    void logout_revokesTokenAndClearsCookie() throws Exception {
        mockMvc.perform(post("/api/auth/logout")
                .header("X-Requested-With", "XMLHttpRequest")
                .cookie(new Cookie("lms_refresh_token", "active-refresh")))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));

        verify(refreshTokenService).revokeToken(eq("active-refresh"));
    }

    @Test
    void me_returnsServerVerifiedUserSessionDto() throws Exception {
        User user = new User("me@virex.com", "pass", User.Role.OPERATOR);
        user.setId(42L);
        user.setMfaEnabled(true);
        user.setMustChangePassword(false);
        CustomUserDetails details = new CustomUserDetails(user);

        when(jwtUtil.extractEmail("valid-jwt")).thenReturn("me@virex.com");
        when(jwtUtil.extractJti("valid-jwt")).thenReturn("jti-42");
        when(jwtUtil.validateToken("valid-jwt", details)).thenReturn(true);
        when(jwtUtil.isPasswordChangeOnlyToken("valid-jwt")).thenReturn(false);
        when(userDetailsService.loadUserByUsername("me@virex.com")).thenReturn(details);
        when(userRepository.findByEmail("me@virex.com")).thenReturn(Optional.of(user));

        mockMvc.perform(get("/api/auth/me")
                .header("Authorization", "Bearer valid-jwt"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(42))
                .andExpect(jsonPath("$.email").value("me@virex.com"))
                .andExpect(jsonPath("$.role").value("OPERATOR"))
                .andExpect(jsonPath("$.mfaEnabled").value(true))
                .andExpect(jsonPath("$.mustChangePassword").value(false));
    }

    @Test
    void setInitialPassword_allowsFreshOAuthOnlyUserAndRejectsStaleSession() throws Exception {
        User oauthUser = new User("oauth@virex.com", null, User.Role.CUSTOMER);
        oauthUser.setId(77L);
        oauthUser.setGoogleId("google-sub-77");
        CustomUserDetails details = new CustomUserDetails(oauthUser);

        when(jwtUtil.extractEmail("fresh-jwt")).thenReturn("oauth@virex.com");
        when(jwtUtil.extractJti("fresh-jwt")).thenReturn("jti-77");
        when(jwtUtil.validateToken("fresh-jwt", details)).thenReturn(true);
        when(jwtUtil.isPasswordChangeOnlyToken("fresh-jwt")).thenReturn(false);
        when(jwtUtil.isMfaSetupOnlyToken("fresh-jwt")).thenReturn(false);
        when(jwtUtil.extractIssuedAt("fresh-jwt")).thenReturn(new java.util.Date());
        when(userDetailsService.loadUserByUsername("oauth@virex.com")).thenReturn(details);
        when(userRepository.findByEmail("oauth@virex.com")).thenReturn(Optional.of(oauthUser));
        when(passwordEncoder.encode("Fresh!OAuth#Pass2026")).thenReturn("encoded-pw");

        mockMvc.perform(post("/api/auth/set-initial-password")
                .header("Authorization", "Bearer fresh-jwt")
                .contentType("application/json")
                .content("{\"newPassword\":\"Fresh!OAuth#Pass2026\"}"))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));

        // Calling again once password is set must be rejected
        oauthUser.setPassword("encoded-pw");
        mockMvc.perform(post("/api/auth/set-initial-password")
                .header("Authorization", "Bearer fresh-jwt")
                .contentType("application/json")
                .content("{\"newPassword\":\"Fresh!OAuth#Pass2026\"}"))
                .andExpect(status().isBadRequest());

        // Stale token (>10m old) is rejected with 401
        oauthUser.setPassword(null);
        when(jwtUtil.extractIssuedAt("stale-jwt")).thenReturn(
                java.util.Date.from(java.time.Instant.now().minusSeconds(900)));
        when(jwtUtil.extractEmail("stale-jwt")).thenReturn("oauth@virex.com");
        when(jwtUtil.extractJti("stale-jwt")).thenReturn("jti-78");
        when(jwtUtil.validateToken("stale-jwt", details)).thenReturn(true);
        when(jwtUtil.isPasswordChangeOnlyToken("stale-jwt")).thenReturn(false);
        when(jwtUtil.isMfaSetupOnlyToken("stale-jwt")).thenReturn(false);

        mockMvc.perform(post("/api/auth/set-initial-password")
                .header("Authorization", "Bearer stale-jwt")
                .contentType("application/json")
                .content("{\"newPassword\":\"Fresh!OAuth#Pass2026\"}"))
                .andExpect(status().isUnauthorized());
    }
}
