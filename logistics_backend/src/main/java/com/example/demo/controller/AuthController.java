package com.example.demo.controller;

import com.example.demo.dto.AuthResponse;
import com.example.demo.dto.ChangePasswordRequest;
import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.MfaCodeRequest;
import com.example.demo.dto.MfaDisableRequest;
import com.example.demo.dto.MfaVerifyRequest;
import com.example.demo.dto.OAuthExchangeRequest;
import com.example.demo.dto.RegisterRequest;
import com.example.demo.dto.SetInitialPasswordRequest;
import com.example.demo.dto.UserSessionDto;
import com.example.demo.entity.SecurityAuditEventType;
import com.example.demo.entity.User;
import com.example.demo.repository.PasswordHistoryRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.security.AppSecurityProperties;
import com.example.demo.security.AuthCookieService;
import com.example.demo.security.ClientIpResolver;
import com.example.demo.security.CustomUserDetails;
import com.example.demo.security.JwtProperties;
import com.example.demo.security.JwtUtil;
import com.example.demo.security.LoginProtectionService;
import com.example.demo.security.MfaService;
import com.example.demo.security.OAuth2OneTimeCodeService;
import com.example.demo.security.PasswordPolicyValidator;
import com.example.demo.security.RefreshTokenService;
import com.example.demo.security.SecurityAuditService;
import com.example.demo.security.TenantContext;
import com.example.demo.security.TokenRevocationService;
import com.example.demo.security.UserDetailsServiceImpl;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.cors.CorsConfiguration;

@Slf4j
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final String CSRF_HEADER_NAME = "X-Requested-With";
    private static final String CSRF_HEADER_VALUE = "XMLHttpRequest";

    private final AuthenticationManager authenticationManager;
    private final UserDetailsServiceImpl userDetailsService;
    private final JwtUtil jwtUtil;
    private final UserRepository userRepository;
    private final PasswordHistoryRepository passwordHistoryRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final TokenRevocationService tokenRevocationService;
    private final LoginProtectionService loginProtectionService;
    private final PasswordPolicyValidator passwordPolicyValidator;
    private final MfaService mfaService;
    private final SecurityAuditService auditService;
    private final JwtProperties jwtProperties;
    private final AppSecurityProperties appSecurityProperties;
    private final AuthCookieService authCookieService;
    private final CorsConfiguration allowedOriginValidator;
    private ClientIpResolver clientIpResolver = ClientIpResolver.defaultUntrusted();
    private OAuth2OneTimeCodeService oAuth2OneTimeCodeService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setClientIpResolver(ClientIpResolver clientIpResolver) {
        if (clientIpResolver != null) {
            this.clientIpResolver = clientIpResolver;
        }
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setOAuth2OneTimeCodeService(OAuth2OneTimeCodeService oAuth2OneTimeCodeService) {
        this.oAuth2OneTimeCodeService = oAuth2OneTimeCodeService;
    }

    public AuthController(AuthenticationManager authenticationManager,
                          UserDetailsServiceImpl userDetailsService,
                          JwtUtil jwtUtil,
                          UserRepository userRepository,
                          PasswordHistoryRepository passwordHistoryRepository,
                          PasswordEncoder passwordEncoder,
                          RefreshTokenService refreshTokenService,
                          TokenRevocationService tokenRevocationService,
                          LoginProtectionService loginProtectionService,
                          PasswordPolicyValidator passwordPolicyValidator,
                          MfaService mfaService,
                          SecurityAuditService auditService,
                          JwtProperties jwtProperties,
                          AppSecurityProperties appSecurityProperties,
                          AuthCookieService authCookieService,
                          Environment environment) {
        this.authenticationManager = authenticationManager;
        this.userDetailsService = userDetailsService;
        this.jwtUtil = jwtUtil;
        this.userRepository = userRepository;
        this.passwordHistoryRepository = passwordHistoryRepository;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokenService = refreshTokenService;
        this.tokenRevocationService = tokenRevocationService;
        this.loginProtectionService = loginProtectionService;
        this.passwordPolicyValidator = passwordPolicyValidator;
        this.mfaService = mfaService;
        this.auditService = auditService;
        this.jwtProperties = jwtProperties;
        this.appSecurityProperties = appSecurityProperties;
        this.authCookieService = authCookieService;
        List<String> configuredOrigins = appSecurityProperties != null
                ? appSecurityProperties.getEffectiveAllowedOrigins()
                : List.of();
        if (configuredOrigins.isEmpty() && environment != null) {
            String legacyCsv = environment.getProperty("cors.allowed-origins", "");
            configuredOrigins = List.of(legacyCsv.split("\\s*,\\s*"));
        }
        this.allowedOriginValidator = new CorsConfiguration();
        this.allowedOriginValidator.setAllowedOriginPatterns(configuredOrigins);
    }

    @GetMapping("/me")
    public ResponseEntity<UserSessionDto> currentSession(Authentication authentication) {
        User user = requireAuthenticatedUser(authentication);
        return ResponseEntity.ok(UserSessionDto.fromUser(user, isPasswordExpired(user)));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request,
                                              HttpServletRequest httpRequest) {
        String normalizedEmail = request.getEmail().trim().toLowerCase(Locale.ROOT);
        String ipAddress = resolveClientIp(httpRequest);
        String userAgent = resolveUserAgent(httpRequest);

        loginProtectionService.checkRateLimit("login", ipAddress, normalizedEmail, userAgent);

        User existingUser = userRepository.findByEmail(normalizedEmail).orElse(null);
        loginProtectionService.checkAccountNotLocked(existingUser, ipAddress, userAgent);

        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(normalizedEmail, request.getPassword()));
        } catch (AuthenticationException ex) {
            loginProtectionService.recordFailedLogin(normalizedEmail, ipAddress, userAgent, "LOGIN_FAILED");
            throw ex;
        }

        CustomUserDetails userDetails = (CustomUserDetails) userDetailsService.loadUserByUsername(normalizedEmail);
        User user = userDetails.getUser();

        if (request.getExpectedRole() != null && user.getRole() != request.getExpectedRole()) {
            auditService.record(
                    SecurityAuditEventType.PORTAL_ROLE_MISMATCH,
                    user.getEmail(),
                    user.getEmail(),
                    user.getRole().name(),
                    request.getExpectedRole().name(),
                    ipAddress,
                    userAgent,
                    "FAILURE",
                    "Cross-portal login attempt rejected",
                    "Expected portal role=" + request.getExpectedRole() + ", actual role=" + user.getRole()
            );
            loginProtectionService.recordFailedLogin(
                    normalizedEmail, ipAddress, userAgent, "LOGIN_FAILED");
            throw new BadCredentialsException("Invalid credentials or selected portal");
        }

        if (user.isMfaEnabled()) {
            String challengeToken = jwtUtil.generateMfaChallengeToken(user.getEmail());
            return ResponseEntity.ok(
                    AuthResponse.mfaChallenge(challengeToken, user.getEmail(), user.getRole().name()));
        }

        loginProtectionService.resetFailedAttempts(user);

        if (isPasswordExpired(user)) {
            return issuePasswordExpiredResponse(user, ipAddress, userAgent);
        }

        if (isMfaEnrollmentRequired(user)) {
            return issueMfaEnrollmentRequiredResponse(user, ipAddress, userAgent);
        }

        return issueAuthenticatedSession(
                user, ipAddress, userAgent, SecurityAuditEventType.LOGIN_SUCCESS, "Password authentication succeeded");
    }

    @PostMapping("/oauth/exchange")
    public ResponseEntity<AuthResponse> exchangeOAuthCode(@Valid @RequestBody OAuthExchangeRequest request,
                                                          HttpServletRequest httpRequest) {
        String ipAddress = resolveClientIp(httpRequest);
        String userAgent = resolveUserAgent(httpRequest);
        loginProtectionService.checkRateLimit("oauth_exchange", ipAddress, null, userAgent);

        if (oAuth2OneTimeCodeService == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
        Long userId = oAuth2OneTimeCodeService.consumeCode(request.getCode());
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        User user = userRepository.findById(userId).orElse(null);
        if (user == null || !user.isEnabled() || user.getRole() != User.Role.CUSTOMER) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(Instant.now())) {
            return ResponseEntity.status(HttpStatus.LOCKED).build();
        }
        if (user.isMfaEnabled()) {
            String challengeToken = jwtUtil.generateMfaChallengeToken(user.getEmail());
            return ResponseEntity.ok(
                    AuthResponse.mfaChallenge(challengeToken, user.getEmail(), user.getRole().name()));
        }
        if (isPasswordExpired(user)) {
            return issuePasswordExpiredResponse(user, ipAddress, userAgent);
        }
        return issueAuthenticatedSession(
                user, ipAddress, userAgent, SecurityAuditEventType.LOGIN_SUCCESS, "Google OAuth2 login succeeded");
    }

    @PostMapping("/mfa/verify")
    public ResponseEntity<AuthResponse> verifyMfa(@Valid @RequestBody MfaVerifyRequest request,
                                                  HttpServletRequest httpRequest) {
        String ipAddress = resolveClientIp(httpRequest);
        String userAgent = resolveUserAgent(httpRequest);
        loginProtectionService.checkRateLimit("mfa", ipAddress, null, userAgent);

        String challengeToken = request.getMfaChallengeToken();
        String email;
        String jti;
        Date expiration;
        try {
            email = jwtUtil.extractEmail(challengeToken);
            jti = jwtUtil.extractJti(challengeToken);
            expiration = jwtUtil.extractExpiration(challengeToken);
            if (jti != null && tokenRevocationService.isRevoked(jti)) {
                auditService.record(SecurityAuditEventType.MFA_VERIFY_FAILED, email, email,
                        null, null, ipAddress, userAgent, "FAILURE",
                        "MFA challenge token already consumed", "MFA challenge token already consumed");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }
            if (!jwtUtil.validateMfaChallengeToken(challengeToken, email)) {
                auditService.record(SecurityAuditEventType.MFA_VERIFY_FAILED, email, email,
                        null, null, ipAddress, userAgent, "FAILURE",
                        "Invalid MFA challenge token", "Invalid MFA challenge token");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }
        } catch (JwtException | IllegalArgumentException ex) {
            auditService.record(SecurityAuditEventType.MFA_VERIFY_FAILED, null, null,
                    null, null, ipAddress, userAgent, "FAILURE",
                    "Expired or malformed MFA challenge token", "Expired or malformed MFA challenge token");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        User user = userRepository.findByEmail(email).orElse(null);
        if (user == null || !user.isEnabled() || !user.isMfaEnabled()) {
            auditService.record(SecurityAuditEventType.MFA_VERIFY_FAILED, email, email,
                    null, null, ipAddress, userAgent, "FAILURE",
                    "MFA not active for account", "MFA not active for account");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        loginProtectionService.checkRateLimit("mfa", ipAddress, user.getEmail(), userAgent);
        loginProtectionService.checkAccountNotLocked(user, ipAddress, userAgent);

        if (!mfaService.verifyTotpOrConsumeRecoveryCode(user, request.getCode())) {
            loginProtectionService.recordFailedLogin(email, ipAddress, userAgent, "MFA_VERIFY_FAILED");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        if (jti != null && expiration != null) {
            tokenRevocationService.revokeJti(jti, expiration.toInstant());
        }

        loginProtectionService.resetFailedAttempts(user);
        auditService.record(SecurityAuditEventType.MFA_VERIFY_SUCCESS, user.getEmail(), user.getEmail(),
                user.getRole().name(), null, ipAddress, userAgent, "SUCCESS",
                null, "Two-factor verification passed");

        if (isPasswordExpired(user)) {
            return issuePasswordExpiredResponse(user, ipAddress, userAgent);
        }

        if (isMfaEnrollmentRequired(user)) {
            return issueMfaEnrollmentRequiredResponse(user, ipAddress, userAgent);
        }

        return issueAuthenticatedSession(
                user, ipAddress, userAgent, SecurityAuditEventType.LOGIN_SUCCESS, "Two-factor login completed");
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request,
                                                 HttpServletRequest httpRequest) {
        String normalizedEmail = request.getEmail().trim().toLowerCase(Locale.ROOT);
        String ipAddress = resolveClientIp(httpRequest);
        String userAgent = resolveUserAgent(httpRequest);

        loginProtectionService.checkRateLimit("register", ipAddress, normalizedEmail, userAgent);

        if (userRepository.existsByEmail(normalizedEmail)
                || userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new IllegalArgumentException("Unable to complete registration with the provided details");
        }

        passwordPolicyValidator.validate(request.getPassword(), normalizedEmail, ipAddress, userAgent);

        User user = new User(
                normalizedEmail,
                passwordEncoder.encode(request.getPassword()),
                User.Role.CUSTOMER
        );
        user.setOrganizationId(TenantContext.DEFAULT_ORGANIZATION_ID);
        user.setPasswordChangedAt(Instant.now());
        User saved = userRepository.save(user);
        passwordPolicyValidator.recordPasswordHash(saved.getId(), saved.getPassword());

        return issueAuthenticatedSession(
                saved, ipAddress, userAgent, SecurityAuditEventType.CUSTOMER_REGISTERED,
                "Public customer registration succeeded");
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(
            HttpServletRequest request,
            @CookieValue(name = "${jwt.cookie.name:lms_refresh_token}", required = false) String refreshToken) {
        String ipAddress = resolveClientIp(request);
        String userAgent = resolveUserAgent(request);

        if (!passesCsrfAndOriginCheck(request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        loginProtectionService.checkRateLimit("refresh", ipAddress, null, userAgent);

        if (refreshToken == null || refreshToken.isBlank()) {
            ResponseCookie cleared = authCookieService.clearRefreshCookie();
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .header(HttpHeaders.SET_COOKIE, cleared.toString())
                    .build();
        }

        try {
            RefreshTokenService.RotationResult rotated = refreshTokenService.rotate(refreshToken, ipAddress, userAgent);
            UserDetails loaded = userDetailsService.loadUserByUsername(rotated.email());
            if (!(loaded instanceof CustomUserDetails userDetails)
                    || !userDetails.isEnabled()
                    || !userDetails.isAccountNonLocked()) {
                refreshTokenService.revokeFamily(rotated.nextToken().tokenFamilyId());
                ResponseCookie cleared = authCookieService.clearRefreshCookie();
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .header(HttpHeaders.SET_COOKIE, cleared.toString())
                        .build();
            }

            User user = userDetails.getUser();
            boolean expiredPassword = isPasswordExpired(user);
            String orgId = TenantContext.normalizeOrganizationId(user.getOrganizationId());
            String accessToken = buildAccessToken(user, orgId, expiredPassword);
            ResponseCookie nextCookie = authCookieService.buildRefreshCookie(rotated.nextToken().rawToken());
            UserSessionDto sessionUser = UserSessionDto.fromUser(user, expiredPassword);

            return ResponseEntity.ok()
                    .header(HttpHeaders.SET_COOKIE, nextCookie.toString())
                    .body(buildAuthResponse(accessToken, sessionUser, expiredPassword));
        } catch (RefreshTokenService.RefreshTokenException ex) {
            ResponseCookie cleared = authCookieService.clearRefreshCookie();
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .header(HttpHeaders.SET_COOKIE, cleared.toString())
                    .build();
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            HttpServletRequest request,
            @CookieValue(name = "${jwt.cookie.name:lms_refresh_token}", required = false) String refreshToken) {
        if (!passesCsrfAndOriginCheck(request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        String ipAddress = resolveClientIp(request);
        String userAgent = resolveUserAgent(request);
        String actorEmail = revokeBearerJtiIfPresent(request);

        if (refreshToken != null && !refreshToken.isBlank()) {
            refreshTokenService.revokeToken(refreshToken);
        }

        auditService.record(SecurityAuditEventType.LOGOUT, actorEmail, actorEmail, ipAddress, userAgent,
                "SUCCESS", "Session refresh family and access token invalidated");

        ResponseCookie cleared = authCookieService.clearRefreshCookie();
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .build();
    }

    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutAll(Authentication authentication, HttpServletRequest request) {
        if (authentication == null || !(authentication.getPrincipal() instanceof CustomUserDetails userDetails)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        String ipAddress = resolveClientIp(request);
        String userAgent = resolveUserAgent(request);
        revokeBearerJtiIfPresent(request);

        User user = userRepository.findByEmail(userDetails.getUsername()).orElse(null);
        if (user != null) {
            user.incrementTokenVersion();
            userRepository.save(user);
            refreshTokenService.revokeAllForUser(user.getId());
        } else {
            refreshTokenService.revokeAllForUser(userDetails.getId());
        }

        auditService.record(SecurityAuditEventType.ALL_SESSIONS_REVOKED,
                userDetails.getUsername(), userDetails.getUsername(),
                userDetails.getRole(), null,
                ipAddress, userAgent, "SUCCESS", null, "All active sessions revoked for user");

        ResponseCookie cleared = authCookieService.clearRefreshCookie();
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .build();
    }

    @GetMapping("/mfa/status")
    public ResponseEntity<Map<String, Object>> mfaStatus(Authentication authentication) {
        User user = requireAuthenticatedUser(authentication);
        int remaining = mfaService.countRemainingRecoveryCodes(user.getId());
        return ResponseEntity.ok(Map.of(
                "enabled", user.isMfaEnabled(),
                "remainingRecoveryCodes", remaining
        ));
    }

    @PostMapping("/mfa/setup")
    public ResponseEntity<Map<String, Object>> setupMfa(Authentication authentication) {
        User user = requireAuthenticatedUser(authentication);
        String rawSecret = mfaService.generateSecret();
        user.setMfaSecret(mfaService.encryptSecret(rawSecret));
        userRepository.save(user);

        String otpauthUri = mfaService.buildOtpAuthUri(user.getEmail(), rawSecret);
        return ResponseEntity.ok(Map.of(
                "secret", rawSecret,
                "otpauthUri", otpauthUri,
                "enabled", user.isMfaEnabled()
        ));
    }

    @PostMapping("/mfa/enable")
    public ResponseEntity<Map<String, Object>> enableMfa(@Valid @RequestBody MfaCodeRequest request,
                                                         Authentication authentication,
                                                         HttpServletRequest httpRequest) {
        User user = requireAuthenticatedUser(authentication);
        String ipAddress = resolveClientIp(httpRequest);
        String userAgent = resolveUserAgent(httpRequest);

        if (user.getMfaSecret() == null || !mfaService.verifyTotpCode(user.getMfaSecret(), request.getCode())) {
            auditService.record(SecurityAuditEventType.MFA_VERIFY_FAILED, user.getEmail(), user.getEmail(),
                    user.getRole().name(), null, ipAddress, userAgent,
                    "FAILURE", "Invalid verification code during MFA enrollment",
                    "Invalid verification code during MFA enrollment");
            throw new IllegalArgumentException("Invalid verification code for MFA setup");
        }

        user.setMfaEnabled(true);
        List<String> recoveryCodes = mfaService.generateAndStoreRecoveryCodes(user);
        userRepository.save(user);

        auditService.record(SecurityAuditEventType.MFA_ENABLED, user.getEmail(), user.getEmail(),
                user.getRole().name(), null, ipAddress, userAgent,
                "SUCCESS", null, "TOTP multi-factor authentication enabled");

        return ResponseEntity.ok(Map.of(
                "enabled", true,
                "recoveryCodes", recoveryCodes
        ));
    }

    @PostMapping("/mfa/disable")
    public ResponseEntity<Map<String, Object>> disableMfa(@Valid @RequestBody MfaDisableRequest request,
                                                          Authentication authentication,
                                                          HttpServletRequest httpRequest) {
        User user = requireAuthenticatedUser(authentication);
        String ipAddress = resolveClientIp(httpRequest);
        String userAgent = resolveUserAgent(httpRequest);

        boolean passwordVerified = user.getPassword() == null
                || (request.getPassword() != null && passwordEncoder.matches(request.getPassword(), user.getPassword()));
        if (!passwordVerified
                || !mfaService.verifyTotpOrConsumeRecoveryCode(user, request.getCode())) {
            auditService.record(SecurityAuditEventType.MFA_VERIFY_FAILED, user.getEmail(), user.getEmail(),
                    user.getRole().name(), null, ipAddress, userAgent,
                    "FAILURE", "Invalid password or verification code during MFA disable",
                    "Invalid password or verification code during MFA disable");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        mfaService.clearMfa(user);
        revokeBearerJtiIfPresent(httpRequest);
        refreshTokenService.revokeAllForUser(user.getId());

        auditService.record(SecurityAuditEventType.MFA_DISABLED, user.getEmail(), user.getEmail(),
                user.getRole().name(), null, ipAddress, userAgent,
                "SUCCESS", null, "TOTP multi-factor authentication disabled and sessions revoked");

        ResponseCookie cleared = authCookieService.clearRefreshCookie();
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .body(Map.of("enabled", false));
    }

    @PostMapping("/change-password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                               Authentication authentication,
                                               HttpServletRequest httpRequest) {
        User user = requireAuthenticatedUser(authentication);
        String ipAddress = resolveClientIp(httpRequest);
        String userAgent = resolveUserAgent(httpRequest);

        if (user.getPassword() != null && (request.getCurrentPassword() == null
                || !passwordEncoder.matches(request.getCurrentPassword(), user.getPassword()))) {
            auditService.record(SecurityAuditEventType.PASSWORD_REJECTED, user.getEmail(), user.getEmail(),
                    user.getRole().name(), null, ipAddress, userAgent,
                    "FAILURE", "Current password verification failed", "Current password verification failed");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        passwordPolicyValidator.validateForUser(user, request.getNewPassword(), ipAddress, userAgent);

        if (user.getId() != null && passwordHistoryRepository
                .findTop5ByUserIdOrderByCreatedAtDescIdDesc(user.getId()).isEmpty()
                && user.getPassword() != null) {
            passwordPolicyValidator.recordPasswordHash(user.getId(), user.getPassword());
        }

        String encodedNewPassword = passwordEncoder.encode(request.getNewPassword());
        user.setPassword(encodedNewPassword);
        user.setPasswordChangedAt(Instant.now());
        user.setMustChangePassword(false);
        user.incrementTokenVersion();
        userRepository.save(user);

        passwordPolicyValidator.recordPasswordHash(user.getId(), encodedNewPassword);

        revokeBearerJtiIfPresent(httpRequest);
        refreshTokenService.revokeAllForUser(user.getId());

        auditService.record(SecurityAuditEventType.PASSWORD_CHANGED, user.getEmail(), user.getEmail(),
                user.getRole().name(), null, ipAddress, userAgent, "SUCCESS",
                null, "Password updated and active sessions revoked");

        ResponseCookie cleared = authCookieService.clearRefreshCookie();
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .build();
    }

    @PostMapping("/set-initial-password")
    public ResponseEntity<Void> setInitialPassword(@Valid @RequestBody SetInitialPasswordRequest request,
                                                   Authentication authentication,
                                                   HttpServletRequest httpRequest) {
        User user = requireAuthenticatedUser(authentication);
        String ipAddress = resolveClientIp(httpRequest);
        String userAgent = resolveUserAgent(httpRequest);

        if (user.getPassword() != null) {
            throw new IllegalArgumentException("Initial password is already configured; use /api/auth/change-password");
        }
        if (user.getGoogleId() == null || user.getGoogleId().isBlank()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        if (!hasFreshAuthentication(httpRequest, Duration.ofMinutes(10))) {
            auditService.record(SecurityAuditEventType.PASSWORD_REJECTED, user.getEmail(), user.getEmail(),
                    user.getRole().name(), null, ipAddress, userAgent,
                    "FAILURE", "Fresh OAuth re-authentication required before setting initial password",
                    "Stale session rejected on /api/auth/set-initial-password");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        passwordPolicyValidator.validateForUser(user, request.getNewPassword(), ipAddress, userAgent);

        String encodedNewPassword = passwordEncoder.encode(request.getNewPassword());
        user.setPassword(encodedNewPassword);
        user.setPasswordChangedAt(Instant.now());
        user.setMustChangePassword(false);
        user.incrementTokenVersion();
        userRepository.save(user);

        passwordPolicyValidator.recordPasswordHash(user.getId(), encodedNewPassword);

        revokeBearerJtiIfPresent(httpRequest);
        refreshTokenService.revokeAllForUser(user.getId());

        auditService.record(SecurityAuditEventType.PASSWORD_CHANGED, user.getEmail(), user.getEmail(),
                user.getRole().name(), null, ipAddress, userAgent, "SUCCESS",
                null, "Initial password configured for OAuth user and active sessions revoked");

        ResponseCookie cleared = authCookieService.clearRefreshCookie();
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .build();
    }

    private boolean hasFreshAuthentication(HttpServletRequest request, Duration maxAge) {
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return false;
        }
        String jwt = authHeader.substring(7).trim();
        if (jwt.isEmpty()) {
            return false;
        }
        try {
            Date issuedAt = jwtUtil.extractIssuedAt(jwt);
            return issuedAt != null && !issuedAt.toInstant().isBefore(Instant.now().minus(maxAge));
        } catch (JwtException | IllegalArgumentException ex) {
            return false;
        }
    }

    private boolean isPasswordExpired(User user) {
        if (user.isMustChangePassword()) {
            return true;
        }
        int maxAgeDays = user.getRole() == User.Role.CUSTOMER
                ? appSecurityProperties.getCustomerPasswordMaxAgeDays()
                : appSecurityProperties.getPasswordMaxAgeDays();
        if (maxAgeDays <= 0 || user.getPasswordChangedAt() == null) {
            return false;
        }
        return user.getPasswordChangedAt().plus(maxAgeDays, ChronoUnit.DAYS).isBefore(Instant.now());
    }

    private boolean isMfaEnrollmentRequired(User user) {
        if (appSecurityProperties == null || !appSecurityProperties.getMfa().isRequireForPrivileged()) {
            return false;
        }
        return (user.getRole() == User.Role.ADMIN || user.getRole() == User.Role.OPERATOR)
                && !user.isMfaEnabled();
    }

    private ResponseEntity<AuthResponse> issueMfaEnrollmentRequiredResponse(User user,
                                                                            String ipAddress,
                                                                            String userAgent) {
        String orgId = TenantContext.normalizeOrganizationId(user.getOrganizationId());
        String restrictedToken = jwtUtil.generateMfaSetupToken(
                user.getEmail(), user.getRole().name(), user.getTokenVersion(), orgId);
        auditService.record(
                SecurityAuditEventType.MFA_VERIFY_FAILED,
                user.getEmail(),
                user.getEmail(),
                user.getRole().name(),
                null,
                ipAddress,
                userAgent,
                "FAILURE",
                "MFA enrollment required for privileged role",
                "Issued restricted mfa-setup-only session"
        );
        return ResponseEntity.ok(
                AuthResponse.mfaEnrollmentRequired(restrictedToken, UserSessionDto.fromUser(user, false, true)));
    }

    private ResponseEntity<AuthResponse> issuePasswordExpiredResponse(User user,
                                                                      String ipAddress,
                                                                      String userAgent) {
        String orgId = TenantContext.normalizeOrganizationId(user.getOrganizationId());
        String restrictedToken = buildAccessToken(user, orgId, true);
        auditService.record(
                SecurityAuditEventType.PASSWORD_EXPIRED,
                user.getEmail(),
                user.getEmail(),
                user.getRole().name(),
                null,
                ipAddress,
                userAgent,
                "FAILURE",
                "Password expired or mandatory rotation required",
                "Issued restricted password-change-only session"
        );
        return ResponseEntity.ok(
                AuthResponse.passwordExpired(restrictedToken, UserSessionDto.fromUser(user, true)));
    }

    private ResponseEntity<AuthResponse> issueAuthenticatedSession(User user,
                                                                 String ipAddress,
                                                                 String userAgent,
                                                                 SecurityAuditEventType auditEvent,
                                                                 String auditDetails) {
        String role = user.getRole().name();
        String orgId = TenantContext.normalizeOrganizationId(user.getOrganizationId());
        String accessToken = buildAccessToken(user, orgId, false);
        RefreshTokenService.IssuedRefreshToken refresh = refreshTokenService.issueNewSession(
                user.getId(), user.getEmail(), ipAddress, userAgent);
        ResponseCookie cookie = authCookieService.buildRefreshCookie(refresh.rawToken());

        auditService.record(auditEvent, user.getEmail(), user.getEmail(), role, null,
                ipAddress, userAgent, "SUCCESS", null, auditDetails);

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(buildAuthResponse(accessToken, UserSessionDto.fromUser(user, false), false));
    }

    private User requireAuthenticatedUser(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof CustomUserDetails customUser)) {
            throw new IllegalArgumentException("Authenticated user required");
        }
        return userRepository.findByEmail(customUser.getUsername())
                .orElseThrow(() -> new IllegalArgumentException("Authenticated user not found"));
    }

    private String revokeBearerJtiIfPresent(HttpServletRequest request) {
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return null;
        }
        String jwt = authHeader.substring(7).trim();
        if (jwt.isEmpty()) {
            return null;
        }
        try {
            String email = jwtUtil.extractEmail(jwt);
            String jti = jwtUtil.extractJti(jwt);
            Date exp = jwtUtil.extractExpiration(jwt);
            if (jti != null && exp != null) {
                tokenRevocationService.revokeJti(jti, exp.toInstant());
            }
            return email;
        } catch (JwtException | IllegalArgumentException ex) {
            return null;
        }
    }

    private String buildAccessToken(User user, String orgId, boolean expiredPassword) {
        if (!TenantContext.DEFAULT_ORGANIZATION_ID.equals(orgId)) {
            return jwtUtil.generateToken(
                    user.getEmail(), user.getRole().name(), user.getTokenVersion(), expiredPassword, orgId);
        }
        return expiredPassword
                ? jwtUtil.generateToken(user.getEmail(), user.getRole().name(), user.getTokenVersion(), true)
                : jwtUtil.generateToken(user.getEmail(), user.getRole().name(), user.getTokenVersion());
    }

    private AuthResponse buildAuthResponse(String accessToken, UserSessionDto user, boolean passwordExpired) {
        AuthResponse resp = new AuthResponse(
                accessToken,
                "Bearer",
                jwtUtil.getAccessExpirationMs(),
                user
        );
        resp.setPasswordExpired(passwordExpired);
        return resp;
    }

    private boolean passesCsrfAndOriginCheck(HttpServletRequest request) {
        String csrfHeader = request.getHeader(CSRF_HEADER_NAME);
        if (!CSRF_HEADER_VALUE.equalsIgnoreCase(csrfHeader)) {
            log.warn("Rejected cookie auth request missing anti-CSRF header {} on path={}",
                    CSRF_HEADER_NAME, request.getRequestURI());
            return false;
        }

        String secFetchSite = request.getHeader("Sec-Fetch-Site");
        if ("cross-site".equalsIgnoreCase(secFetchSite)) {
            log.warn("Rejected cross-site Sec-Fetch-Site request on path={}", request.getRequestURI());
            return false;
        }

        String origin = request.getHeader("Origin");
        if (origin != null && !origin.isBlank()) {
            return isAllowedOrigin(origin);
        }

        String referer = request.getHeader("Referer");
        if (referer != null && !referer.isBlank()) {
            try {
                URI uri = URI.create(referer);
                if (uri.getScheme() == null || uri.getHost() == null) {
                    return false;
                }
                String derivedOrigin = uri.getPort() > 0
                        ? uri.getScheme() + "://" + uri.getHost() + ":" + uri.getPort()
                        : uri.getScheme() + "://" + uri.getHost();
                return isAllowedOrigin(derivedOrigin);
            } catch (IllegalArgumentException ex) {
                return false;
            }
        }
        String userAgent = request.getHeader("User-Agent");
        if (userAgent != null && (userAgent.contains("Mozilla/") || userAgent.contains("Chrome/")
                || userAgent.contains("Safari/") || userAgent.contains("Firefox/"))) {
            log.warn("Rejected browser cookie auth request missing Origin and Referer on path={}",
                    request.getRequestURI());
            return false;
        }
        return true;
    }

    private boolean isAllowedOrigin(String origin) {
        String checked = allowedOriginValidator.checkOrigin(origin);
        if (checked == null) {
            log.warn("Rejected cookie auth request from disallowed origin={}", origin);
            return false;
        }
        return true;
    }

    private String resolveClientIp(HttpServletRequest request) {
        return clientIpResolver.resolveClientIp(request);
    }

    private String resolveUserAgent(HttpServletRequest request) {
        return request.getHeader("User-Agent");
    }
}
