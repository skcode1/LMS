package com.example.demo.security;

import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.Locale;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Handles successful OAuth2 authentication by issuing a single-use opaque exchange code
 * and redirecting to the frontend callback without exposing raw JWTs or user PII in URLs.
 */
@Component
public class OAuth2SuccessHandler implements AuthenticationSuccessHandler {

    private final UserRepository userRepository;
    private final OAuth2OneTimeCodeService oneTimeCodeService;
    private final String frontendUrl;

    @Autowired
    public OAuth2SuccessHandler(
            UserRepository userRepository,
            ObjectProvider<OAuth2OneTimeCodeService> oneTimeCodeServiceProvider,
            @Value("${app.frontend.url:http://localhost:5173}") String frontendUrl
    ) {
        this.userRepository = userRepository;
        this.oneTimeCodeService = oneTimeCodeServiceProvider != null
                ? oneTimeCodeServiceProvider.getIfAvailable()
                : null;
        this.frontendUrl = (frontendUrl == null || frontendUrl.isBlank())
                ? "http://localhost:5173"
                : frontendUrl.trim().replaceAll("/+$", "");
    }

    public OAuth2SuccessHandler(
            UserRepository userRepository,
            OAuth2OneTimeCodeService oneTimeCodeService,
            String frontendUrl
    ) {
        this.userRepository = userRepository;
        this.oneTimeCodeService = oneTimeCodeService;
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
        Boolean emailVerified = oAuth2User.getAttribute("email_verified");

        if (rawEmail == null || rawEmail.isBlank()) {
            redirectLoginError(response, "oauth_email_missing");
            return;
        }
        if (!Boolean.TRUE.equals(emailVerified)) {
            redirectLoginError(response, "oauth_unverified_email");
            return;
        }

        String normalizedEmail = rawEmail.trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByGoogleId(googleId)
                .or(() -> userRepository.findByEmailIgnoreCaseForUpdate(normalizedEmail))
                .orElse(null);

        if (user == null) {
            redirectLoginError(response, "oauth_failed");
            return;
        }
        if (!user.isEnabled()) {
            redirectLoginError(response, "account_disabled");
            return;
        }
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(Instant.now())) {
            redirectLoginError(response, "account_locked");
            return;
        }
        if (user.getRole() != User.Role.CUSTOMER) {
            redirectLoginError(response, "oauth_privileged_blocked");
            return;
        }

        if (oneTimeCodeService == null || user.getId() == null) {
            redirectLoginError(response, "oauth_failed");
            return;
        }

        String exchangeCode = oneTimeCodeService.issueCode(user.getId());
        String redirectUrl = UriComponentsBuilder.fromUriString(frontendUrl)
                .path("/oauth/callback")
                .queryParam("code", exchangeCode)
                .queryParam("provider", "google")
                .build()
                .encode()
                .toUriString();

        response.sendRedirect(redirectUrl);
    }

    private void redirectLoginError(HttpServletResponse response, String errorCode) throws IOException {
        String redirectUrl = UriComponentsBuilder.fromUriString(frontendUrl)
                .path("/login")
                .queryParam("error", errorCode)
                .build()
                .encode()
                .toUriString();
        response.sendRedirect(redirectUrl);
    }
}
