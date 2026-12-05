package com.example.demo.security;

import java.time.Duration;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

/**
 * Builds and clears HttpOnly, SameSite, Path-scoped refresh-token cookies consistently
 * across login, registration, rotation, logout, and password-change endpoints.
 */
@Service
public class AuthCookieService {

    private final JwtProperties jwtProperties;
    private final AppSecurityProperties appSecurityProperties;

    public AuthCookieService(JwtProperties jwtProperties, AppSecurityProperties appSecurityProperties) {
        this.jwtProperties = jwtProperties;
        this.appSecurityProperties = appSecurityProperties;
    }

    public ResponseCookie buildRefreshCookie(String rawToken) {
        return buildCookie(rawToken, Duration.ofMillis(jwtProperties.getRefreshExpirationMs()));
    }

    public ResponseCookie clearRefreshCookie() {
        return buildCookie("", Duration.ZERO);
    }

    private ResponseCookie buildCookie(String value, Duration maxAge) {
        JwtProperties.Cookie cfg = jwtProperties.getCookie();
        Boolean overrideSecure = appSecurityProperties != null && appSecurityProperties.getCookie() != null
                ? appSecurityProperties.getCookie().getSecure()
                : null;
        boolean secure = overrideSecure != null ? overrideSecure : cfg.isSecure();
        return ResponseCookie.from(cfg.getName(), value)
                .httpOnly(true)
                .secure(secure)
                .sameSite(cfg.getSameSite())
                .path(cfg.getPath())
                .maxAge(maxAge)
                .build();
    }
}
