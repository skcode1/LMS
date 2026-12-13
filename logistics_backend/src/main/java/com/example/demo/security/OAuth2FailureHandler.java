package com.example.demo.security;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Handles OAuth2 authentication failures by logging the exact reason and
 * redirecting to the frontend login page with a normalized error code.
 */
@Slf4j
@Component
public class OAuth2FailureHandler implements AuthenticationFailureHandler {

    private final String frontendUrl;

    public OAuth2FailureHandler(@Value("${app.frontend.url:http://localhost:5173}") String frontendUrl) {
        this.frontendUrl = (frontendUrl == null || frontendUrl.isBlank())
                ? "http://localhost:5173"
                : frontendUrl.trim().replaceAll("/+$", "");
    }

    @Override
    public void onAuthenticationFailure(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException exception
    ) throws IOException, ServletException {
        String errorCode = "oauth_failed";
        String errorDescription = exception != null ? exception.getMessage() : "";
        if (exception instanceof OAuth2AuthenticationException oauthEx && oauthEx.getError() != null) {
            errorCode = oauthEx.getError().getErrorCode();
            errorDescription = oauthEx.getError().getDescription();
        }

        log.warn("Google OAuth2 authentication failed: exception={} code={} description={}",
                exception != null ? exception.getClass().getSimpleName() : "unknown",
                errorCode,
                errorDescription);

        String normalizedCode = errorCode != null ? errorCode.toLowerCase(Locale.ROOT) : "oauth_failed";
        String frontendError = switch (normalizedCode) {
            case "oauth_email_unverified" -> "oauth_unverified_email";
            case "oauth_email_missing" -> "oauth_email_missing";
            case "account_disabled" -> "account_disabled";
            case "account_locked" -> "account_locked";
            case "oauth_privileged_role_forbidden", "oauth_privileged_role_blocked" -> "oauth_privileged_blocked";
            case "invalid_request", "invalid_grant" -> "invalid_state";
            default -> "oauth_failed";
        };

        String redirectUrl = UriComponentsBuilder.fromUriString(frontendUrl)
                .path("/login")
                .queryParam("error", frontendError)
                .build()
                .encode()
                .toUriString();

        response.sendRedirect(redirectUrl);
    }
}
