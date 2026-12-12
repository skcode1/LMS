package com.example.demo.security;

import com.example.demo.security.JwtUtil;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Handles OAuth2 authentication failures by redirecting to the frontend
 * login page with a structured error code.
 */
@Component
public class OAuth2FailureHandler implements AuthenticationFailureHandler {

    private final String frontendLoginUrl;

    public OAuth2FailureHandler(@Value("${app.frontend.url:http://localhost:5173}") String frontendUrl) {
        this.frontendLoginUrl = frontendUrl + "/login";
    }

    @Override
    public void onAuthenticationFailure(
            HttpServletRequest request,
            HttpServletResponse response,
            OAuth2AuthenticationException exception
    ) throws IOException, ServletException {
        String errorCode = exception.getError().getErrorCode();
        String errorDescription = exception.getError().getDescription();

        // Normalize common error codes for the frontend
        String frontendError;
        switch (errorCode) {
            case "oauth_email_unverified":
                frontendError = "oauth_unverified_email";
                break;
            case "oauth_email_missing":
                frontendError = "oauth_email_missing";
                break;
            case "invalid_request":
            case "invalid_grant":
                frontendError = "invalid_state";
                break;
            default:
                frontendError = "oauth_failed";
                break;
        }

        String redirectUrl = frontendLoginUrl + "?"
                + "error=" + URLEncoder.encode(frontendError, StandardCharsets.UTF_8)
                + "&description=" + URLEncoder.encode(errorDescription != null ? errorDescription : "", StandardCharsets.UTF_8);

        response.sendRedirect(redirectUrl);
    }
}
