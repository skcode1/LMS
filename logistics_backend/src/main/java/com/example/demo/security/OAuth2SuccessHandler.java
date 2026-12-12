package com.example.demo.security;

import com.example.demo.entity.SecurityAuditEventType;
import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Handles successful OAuth2 authentication by issuing a JWT access token
 * (and HttpOnly refresh cookie when available) and redirecting to the frontend callback.
 */
@Component
public class OAuth2SuccessHandler implements AuthenticationSuccessHandler {

    private final JwtUtil jwtUtil;
    private final UserRepository userRepository;
    private final RefreshTokenService refreshTokenService;
    private final AuthCookieService authCookieService;
    private final ClientIpResolver clientIpResolver;
    private final SecurityAuditService auditService;
    private final String frontendUrl;

    @Autowired
    public OAuth2SuccessHandler(
            JwtUtil jwtUtil,
            UserRepository userRepository,
            ObjectProvider<RefreshTokenService> refreshTokenServiceProvider,
            ObjectProvider<AuthCookieService> authCookieServiceProvider,
            ObjectProvider<ClientIpResolver> clientIpResolverProvider,
            ObjectProvider<SecurityAuditService> auditServiceProvider,
            @Value("${app.frontend.url:http://localhost:5173}") String frontendUrl
    ) {
        this.jwtUtil = jwtUtil;
        this.userRepository = userRepository;
        this.refreshTokenService = refreshTokenServiceProvider != null
                ? refreshTokenServiceProvider.getIfAvailable()
                : null;
        this.authCookieService = authCookieServiceProvider != null
                ? authCookieServiceProvider.getIfAvailable()
                : null;
        this.clientIpResolver = clientIpResolverProvider != null && clientIpResolverProvider.getIfAvailable() != null
                ? clientIpResolverProvider.getIfAvailable()
                : ClientIpResolver.defaultUntrusted();
        this.auditService = auditServiceProvider != null ? auditServiceProvider.getIfAvailable() : null;
        this.frontendUrl = (frontendUrl == null || frontendUrl.isBlank())
                ? "http://localhost:5173"
                : frontendUrl.trim().replaceAll("/+$", "");
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request,
                                        HttpServletResponse response,
                                        Authentication authentication) throws IOException, ServletException {
        OAuth2User oAuth2User = (OAuth2User) authentication.getPrincipal();

        String rawEmail = oAuth2User.getAttribute("email");
        String googleId = oAuth2User.getName();
        String fullName = oAuth2User.getAttribute("name");
        String picture = oAuth2User.getAttribute("picture");

        if (rawEmail == null || rawEmail.isBlank()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Google account email is missing");
            return;
        }

        String normalizedEmail = rawEmail.trim().toLowerCase(Locale.ROOT);

        User user = userRepository.findByGoogleId(googleId)
                .or(() -> userRepository.findByEmailIgnoreCaseForUpdate(normalizedEmail))
                .orElseGet(() -> {
                    User newUser = new User();
                    newUser.setEmail(normalizedEmail);
                    newUser.setPassword(null);
                    newUser.setRole(User.Role.CUSTOMER);
                    newUser.setOrganizationId(TenantContext.DEFAULT_ORGANIZATION_ID);
                    newUser.setGoogleId(googleId);
                    newUser.setEmailVerified(true);
                    newUser.setFullName(fullName);
                    newUser.setPicture(picture);
                    return userRepository.save(newUser);
                });

        String orgId = TenantContext.normalizeOrganizationId(user.getOrganizationId());
        String token = jwtUtil.generateToken(
                user.getEmail(),
                user.getRole().name(),
                user.getTokenVersion(),
                user.isMustChangePassword(),
                orgId
        );

        String ipAddress = clientIpResolver.resolveClientIp(request);
        String userAgent = request.getHeader("User-Agent");

        if (refreshTokenService != null && authCookieService != null && user.getId() != null) {
            RefreshTokenService.IssuedRefreshToken refresh =
                    refreshTokenService.issueNewSession(user.getId(), user.getEmail(), ipAddress, userAgent);
            ResponseCookie cookie = authCookieService.buildRefreshCookie(refresh.rawToken());
            response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        }

        if (auditService != null) {
            auditService.record(
                    SecurityAuditEventType.LOGIN_SUCCESS,
                    user.getEmail(),
                    user.getEmail(),
                    user.getRole().name(),
                    null,
                    ipAddress,
                    userAgent,
                    "SUCCESS",
                    null,
                    "Google OAuth2 login succeeded"
            );
        }

        String redirectUrl = UriComponentsBuilder.fromUriString(frontendUrl)
                .path("/oauth/callback")
                .queryParam("token", token)
                .queryParam("email", user.getEmail())
                .queryParam("role", user.getRole().name())
                .queryParam("provider", "google")
                .build()
                .encode()
                .toUriString();

        response.sendRedirect(redirectUrl);
    }
}
