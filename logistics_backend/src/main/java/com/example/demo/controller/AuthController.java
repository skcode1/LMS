package com.example.demo.controller;

import com.example.demo.dto.AuthResponse;
import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.RegisterRequest;
import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import com.example.demo.security.CustomUserDetails;
import com.example.demo.security.JwtProperties;
import com.example.demo.security.JwtUtil;
import com.example.demo.security.RefreshTokenService;
import com.example.demo.security.UserDetailsServiceImpl;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.CookieValue;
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
    private final JwtProperties jwtProperties;
    private final CorsConfiguration allowedOriginValidator;

    public AuthController(AuthenticationManager authenticationManager,
                          UserDetailsServiceImpl userDetailsService,
                          JwtUtil jwtUtil,
                          UserRepository userRepository,
                          PasswordEncoder passwordEncoder,
                          RefreshTokenService refreshTokenService,
                          JwtProperties jwtProperties,
                          @Value("${cors.allowed-origins:http://localhost:5173}") String allowedOriginsCsv) {
        this.authenticationManager = authenticationManager;
        this.userDetailsService = userDetailsService;
        this.jwtUtil = jwtUtil;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokenService = refreshTokenService;
        this.jwtProperties = jwtProperties;
        this.allowedOriginValidator = new CorsConfiguration();
        this.allowedOriginValidator.setAllowedOriginPatterns(List.of(allowedOriginsCsv.split("\\s*,\\s*")));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        String normalizedEmail = request.getEmail().trim().toLowerCase(Locale.ROOT);
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(normalizedEmail, request.getPassword()));
        CustomUserDetails userDetails = (CustomUserDetails) userDetailsService.loadUserByUsername(normalizedEmail);
        String role = userDetails.getRole();
        String accessToken = jwtUtil.generateToken(userDetails.getUsername(), role);
        RefreshTokenService.IssuedRefreshToken refresh = refreshTokenService.issueNewSession(
                userDetails.getId(), userDetails.getUsername());
        ResponseCookie cookie = buildRefreshCookie(
                refresh.rawToken(), Duration.ofMillis(jwtProperties.getRefreshExpirationMs()));

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(buildAuthResponse(accessToken, userDetails.getUsername(), role));
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        String normalizedEmail = request.getEmail().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new IllegalArgumentException("Email already registered");
        }
        User user = new User(
                normalizedEmail,
                passwordEncoder.encode(request.getPassword()),
                User.Role.CUSTOMER
        );
        User saved = userRepository.save(user);
        log.info("Security audit: public registration created user={} role={}",
                saved.getEmail(), saved.getRole());

        String accessToken = jwtUtil.generateToken(saved.getEmail(), saved.getRole().name());
        RefreshTokenService.IssuedRefreshToken refresh = refreshTokenService.issueNewSession(
                saved.getId(), saved.getEmail());
        ResponseCookie cookie = buildRefreshCookie(
                refresh.rawToken(), Duration.ofMillis(jwtProperties.getRefreshExpirationMs()));

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(buildAuthResponse(accessToken, saved.getEmail(), saved.getRole().name()));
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

        try {
            RefreshTokenService.RotationResult rotated = refreshTokenService.rotate(refreshToken);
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
        if (refreshToken != null && !refreshToken.isBlank()) {
            refreshTokenService.revokeToken(refreshToken);
        }
        ResponseCookie cleared = buildRefreshCookie("", Duration.ZERO);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .build();
    }

    private AuthResponse buildAuthResponse(String accessToken, String email, String role) {
        return new AuthResponse(
                accessToken,
                "Bearer",
                jwtProperties.getAccessExpirationMs(),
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
}
