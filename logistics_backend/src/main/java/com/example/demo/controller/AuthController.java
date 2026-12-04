package com.example.demo.controller;

import com.example.demo.dto.AuthResponse;
import com.example.demo.dto.ChangePasswordRequest;
import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.MfaCodeRequest;
import com.example.demo.dto.MfaDisableRequest;
import com.example.demo.dto.MfaVerifyRequest;
import com.example.demo.dto.RegisterRequest;
import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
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
import io.jsonwebtoken.JwtException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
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
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final TokenRevocationService tokenRevocationService;
    private final LoginProtectionService loginProtectionService;
    private final PasswordPolicyValidator passwordPolicyValidator;
    private final MfaService mfaService;
    private final SecurityAuditService auditService;
    private final JwtProperties jwtProperties;
    private final CorsConfiguration allowedOriginValidator;

    public AuthController(AuthenticationManager authenticationManager,
                          UserDetailsServiceImpl userDetailsService,
                          JwtUtil jwtUtil,
                          UserRepository userRepository,
                          PasswordEncoder passwordEncoder,
                          RefreshTokenService refreshTokenService,
                          TokenRevocationService tokenRevocationService,
                          LoginProtectionService loginProtectionService,
                          PasswordPolicyValidator passwordPolicyValidator,
                          MfaService mfaService,
                          SecurityAuditService auditService,
                          JwtProperties jwtProperties,
                          @Value("${cors.allowed-origins:}") String allowedOriginsCsv) {
        this.authenticationManager = authenticationManager;
        this.userDetailsService = userDetailsService;
        this.jwtUtil = jwtUtil;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokenService = refreshTokenService;
        this.tokenRevocationService = tokenRevocationService;
        this.loginProtectionService = loginProtectionService;
        this.passwordPolicyValidator = passwordPolicyValidator;
        this.mfaService = mfaService;
        this.auditService = auditService;
        this.jwtProperties = jwtProperties;
        this.allowedOriginValidator = new CorsConfiguration();
        this.allowedOriginValidator.setAllowedOriginPatterns(List.of(allowedOriginsCsv.split("\\s*,\\s*")));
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
            loginProtectionService.recordFailedLogin(normalizedEmail, ipAddress, userAgent, "LOGIN_FAILURE");
            throw ex;
        }

        CustomUserDetails userDetails = (CustomUserDetails) userDetailsService.loadUserByUsername(normalizedEmail);
        User user = userDetails.getUser();

        if (request.getExpectedRole() != null && user.getRole() != request.getExpectedRole()) {
            auditService.record(
                    "PORTAL_ROLE_MISMATCH",
                    user.getEmail(),
                    user.getEmail(),
                    ipAddress,
                    userAgent,
                    "FAILURE",
                    "Expected portal role=" + request.getExpectedRole() + ", actual role=" + user.getRole()
            );
            loginProtectionService.recordFailedLogin(
                    normalizedEmail, ipAddress, userAgent, "LOGIN_FAILURE");
            throw new BadCredentialsException("Invalid credentials or selected portal");
        }

        if (user.isMfaEnabled()) {
            String challengeToken = jwtUtil.generateMfaChallengeToken(user.getEmail());
            return ResponseEntity.ok(
                    AuthResponse.mfaChallenge(challengeToken, user.getEmail(), user.getRole().name()));
        }

        loginProtectionService.resetFailedAttempts(user);
        return issueAuthenticatedSession(user.getId(), user.getEmail(), user.getRole().name(), ipAddress, userAgent,
                "LOGIN_SUCCESS", "Password authentication succeeded");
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
                auditService.record("MFA_FAILED", email, email, ipAddress, userAgent, "FAILURE",
                        "MFA challenge token already consumed");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }
            if (!jwtUtil.validateMfaChallengeToken(challengeToken, email)) {
                auditService.record("MFA_FAILED", email, email, ipAddress, userAgent, "FAILURE",
                        "Invalid MFA challenge token");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }
        } catch (JwtException | IllegalArgumentException ex) {
            auditService.record("MFA_FAILED", null, null, ipAddress, userAgent, "FAILURE",
                    "Expired or malformed MFA challenge token");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        User user = userRepository.findByEmail(email).orElse(null);
        if (user == null || !user.isEnabled() || !user.isMfaEnabled()) {
            auditService.record("MFA_FAILED", email, email, ipAddress, userAgent, "FAILURE",
                    "MFA not active for account");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        loginProtectionService.checkAccountNotLocked(user, ipAddress, userAgent);

        if (!mfaService.verifyTotpOrConsumeRecoveryCode(user, request.getCode())) {
            loginProtectionService.recordFailedLogin(email, ipAddress, userAgent, "MFA_FAILED");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        if (jti != null && expiration != null) {
            tokenRevocationService.revokeJti(jti, expiration.toInstant());
        }

        loginProtectionService.resetFailedAttempts(user);
        auditService.record("MFA_VERIFIED", user.getEmail(), user.getEmail(), ipAddress, userAgent, "SUCCESS",
                "Two-factor verification passed");

        return issueAuthenticatedSession(user.getId(), user.getEmail(), user.getRole().name(), ipAddress, userAgent,
                "LOGIN_SUCCESS", "Two-factor login completed");
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request,
                                                 HttpServletRequest httpRequest) {
        String normalizedEmail = request.getEmail().trim().toLowerCase(Locale.ROOT);
        String ipAddress = resolveClientIp(httpRequest);
        String userAgent = resolveUserAgent(httpRequest);

        loginProtectionService.checkRateLimit("register", ipAddress, normalizedEmail, userAgent);

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new IllegalArgumentException("Email already registered");
        }

        passwordPolicyValidator.validate(request.getPassword(), normalizedEmail, ipAddress, userAgent);

        User user = new User(
                normalizedEmail,
                passwordEncoder.encode(request.getPassword()),
                User.Role.CUSTOMER
        );
        user.setPasswordChangedAt(Instant.now());
        User saved = userRepository.save(user);

        return issueAuthenticatedSession(saved.getId(), saved.getEmail(), saved.getRole().name(), ipAddress, userAgent,
                "USER_REGISTERED", "Public customer registration succeeded");
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(
            HttpServletRequest request,
            @CookieValue(name = "${jwt.cookie.name:lms_refresh_token}", required = false) String refreshToken) {
        if (!passesCsrfAndOriginCheck(request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        if (refreshToken == null || refreshToken.isBlank()) {
            ResponseCookie cleared = buildRefreshCookie("", Duration.ZERO);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .header(HttpHeaders.SET_COOKIE, cleared.toString())
                    .build();
        }

        String ipAddress = resolveClientIp(request);
        String userAgent = resolveUserAgent(request);

        try {
            RefreshTokenService.RotationResult rotated = refreshTokenService.rotate(refreshToken, ipAddress, userAgent);
            UserDetails loaded = userDetailsService.loadUserByUsername(rotated.email());
            if (!(loaded instanceof CustomUserDetails userDetails)
                    || !userDetails.isEnabled()
                    || !userDetails.isAccountNonLocked()) {
                refreshTokenService.revokeFamily(rotated.nextToken().tokenFamilyId());
                ResponseCookie cleared = buildRefreshCookie("", Duration.ZERO);
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .header(HttpHeaders.SET_COOKIE, cleared.toString())
                        .build();
            }

            String accessToken = jwtUtil.generateToken(userDetails.getUsername(), userDetails.getRole());
            ResponseCookie nextCookie = buildRefreshCookie(
                    rotated.nextToken().rawToken(), Duration.ofMillis(jwtProperties.getRefreshExpirationMs()));

            return ResponseEntity.ok()
                    .header(HttpHeaders.SET_COOKIE, nextCookie.toString())
                    .body(buildAuthResponse(accessToken, userDetails.getUsername(), userDetails.getRole()));
        } catch (RefreshTokenService.RefreshTokenException ex) {
            ResponseCookie cleared = buildRefreshCookie("", Duration.ZERO);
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

        auditService.record("LOGOUT", actorEmail, actorEmail, ipAddress, userAgent, "SUCCESS",
                "Session refresh family and access token invalidated");

        ResponseCookie cleared = buildRefreshCookie("", Duration.ZERO);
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
        refreshTokenService.revokeAllForUser(userDetails.getId());

        auditService.record("LOGOUT", userDetails.getUsername(), userDetails.getUsername(),
                ipAddress, userAgent, "SUCCESS", "All sessions revoked for user");

        ResponseCookie cleared = buildRefreshCookie("", Duration.ZERO);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .build();
    }

    @GetMapping("/mfa/status")
    public ResponseEntity<Map<String, Object>> mfaStatus(Authentication authentication) {
        User user = requireAuthenticatedUser(authentication);
        return ResponseEntity.ok(Map.of("enabled", user.isMfaEnabled()));
    }

    @PostMapping("/mfa/setup")
    public ResponseEntity<Map<String, Object>> setupMfa(Authentication authentication) {
        User user = requireAuthenticatedUser(authentication);
        String secret = mfaService.generateSecret();
        user.setMfaSecret(secret);
        userRepository.save(user);

        String otpauthUri = mfaService.buildOtpAuthUri(user.getEmail(), secret);
        return ResponseEntity.ok(Map.of(
                "secret", secret,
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
            auditService.record("MFA_FAILED", user.getEmail(), user.getEmail(), ipAddress, userAgent,
                    "FAILURE", "Invalid verification code during MFA enrollment");
            throw new IllegalArgumentException("Invalid verification code for MFA setup");
        }

        user.setMfaEnabled(true);
        List<String> recoveryCodes = mfaService.generateAndStoreRecoveryCodes(user);
        userRepository.save(user);

        auditService.record("MFA_ENROLLED", user.getEmail(), user.getEmail(), ipAddress, userAgent,
                "SUCCESS", "TOTP multi-factor authentication enabled");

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

        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())
                || !mfaService.verifyTotpOrConsumeRecoveryCode(user, request.getCode())) {
            auditService.record("MFA_FAILED", user.getEmail(), user.getEmail(), ipAddress, userAgent,
                    "FAILURE", "Invalid password or verification code during MFA disable");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        user.setMfaEnabled(false);
        user.setMfaSecret(null);
        user.setMfaRecoveryCodes(null);
        userRepository.save(user);

        auditService.record("MFA_DISABLED", user.getEmail(), user.getEmail(), ipAddress, userAgent,
                "SUCCESS", "TOTP multi-factor authentication disabled");

        return ResponseEntity.ok(Map.of("enabled", false));
    }

    @PostMapping("/change-password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                               Authentication authentication,
                                               HttpServletRequest httpRequest) {
        User user = requireAuthenticatedUser(authentication);
        String ipAddress = resolveClientIp(httpRequest);
        String userAgent = resolveUserAgent(httpRequest);

        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPassword())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        passwordPolicyValidator.validate(request.getNewPassword(), user.getEmail(), ipAddress, userAgent);

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        user.setPasswordChangedAt(Instant.now());
        userRepository.save(user);

        revokeBearerJtiIfPresent(httpRequest);
        refreshTokenService.revokeAllForUser(user.getId());

        auditService.record("PASSWORD_CHANGED", user.getEmail(), user.getEmail(), ipAddress, userAgent,
                "SUCCESS", "Password updated and active sessions revoked");

        ResponseCookie cleared = buildRefreshCookie("", Duration.ZERO);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .build();
    }

    private ResponseEntity<AuthResponse> issueAuthenticatedSession(Long userId,
                                                                 String email,
                                                                 String role,
                                                                 String ipAddress,
                                                                 String userAgent,
                                                                 String auditEvent,
                                                                 String auditDetails) {
        String accessToken = jwtUtil.generateToken(email, role);
        RefreshTokenService.IssuedRefreshToken refresh = refreshTokenService.issueNewSession(
                userId, email, ipAddress, userAgent);
        ResponseCookie cookie = buildRefreshCookie(
                refresh.rawToken(), Duration.ofMillis(jwtProperties.getRefreshExpirationMs()));

        auditService.record(auditEvent, email, email, ipAddress, userAgent, "SUCCESS", auditDetails);

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(buildAuthResponse(accessToken, email, role));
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

    private AuthResponse buildAuthResponse(String accessToken, String email, String role) {
        return new AuthResponse(
                accessToken,
                "Bearer",
                jwtUtil.getAccessExpirationMs(),
                email,
                role
        );
    }

    private ResponseCookie buildRefreshCookie(String value, Duration maxAge) {
        JwtProperties.Cookie cfg = jwtProperties.getCookie();
        return ResponseCookie.from(cfg.getName(), value)
                .httpOnly(true)
                .secure(cfg.isSecure())
                .sameSite(cfg.getSameSite())
                .path(cfg.getPath())
                .maxAge(maxAge)
                .build();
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
        if (request == null) {
            return null;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private String resolveUserAgent(HttpServletRequest request) {
        return request != null ? request.getHeader("User-Agent") : null;
    }
}
