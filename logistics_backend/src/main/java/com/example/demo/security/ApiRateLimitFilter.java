package com.example.demo.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Enforces tiered API throttling across authenticated reads, anonymous routes,
 * and state-mutating write operations, emitting X-RateLimit-* and Retry-After headers.
 */
public class ApiRateLimitFilter extends OncePerRequestFilter {

    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

    private final ApiRateLimitService rateLimitService;
    private final ClientIpResolver clientIpResolver;

    public ApiRateLimitFilter(ApiRateLimitService rateLimitService) {
        this(rateLimitService, null);
    }

    public ApiRateLimitFilter(ApiRateLimitService rateLimitService, ClientIpResolver clientIpResolver) {
        this.rateLimitService = rateLimitService;
        this.clientIpResolver = clientIpResolver != null ? clientIpResolver : ClientIpResolver.defaultUntrusted();
    }

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) {
            return true;
        }
        if (uri.startsWith("/oauth2/") || uri.startsWith("/login/oauth2/")) {
            return false;
        }
        if (!uri.startsWith("/api/")) {
            return true;
        }
        // Auth login/register/mfa/oauth-exchange endpoints are protected by LoginProtectionService's stricter checks.
        return uri.equals("/api/auth/login")
                || uri.equals("/api/auth/register")
                || uri.equals("/api/auth/mfa/verify")
                || uri.equals("/api/auth/oauth/exchange");
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain)
            throws ServletException, IOException {
        if (rateLimitService == null || !rateLimitService.isEnabled()) {
            filterChain.doFilter(request, response);
            return;
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean isAuthenticated = auth != null
                && auth.isAuthenticated()
                && !(auth instanceof AnonymousAuthenticationToken)
                && auth.getName() != null;

        String uri = request.getRequestURI();
        boolean isOAuthPath = uri != null && (uri.startsWith("/oauth2/") || uri.startsWith("/login/oauth2/"));
        boolean isPublicTrackPath = uri != null && uri.startsWith("/api/public/tracking/");
        boolean isWrite = WRITE_METHODS.contains(request.getMethod());
        ApiRateLimitProperties props = rateLimitService.getProperties();
        String tier;
        int limit;
        if (isPublicTrackPath) {
            tier = "public_track";
            limit = 30;
        } else if (isOAuthPath) {
            tier = "oauth";
            limit = Math.min(props.getAnonymousRequestsPerMinute(), 20);
        } else if (isWrite) {
            tier = "write";
            limit = props.getWriteRequestsPerMinute();
        } else if (isAuthenticated) {
            tier = "auth-read";
            limit = props.getAuthenticatedRequestsPerMinute();
        } else {
            tier = "anon-read";
            limit = props.getAnonymousRequestsPerMinute();
        }

        String subjectKey = (isAuthenticated && !isOAuthPath && !isPublicTrackPath)
                ? auth.getName()
                : resolveClientIp(request);
        ApiRateLimitService.RateLimitResult result = rateLimitService.check(tier, subjectKey, limit);

        response.setHeader("X-RateLimit-Limit", String.valueOf(result.limit()));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(result.remaining()));

        if (!result.allowed()) {
            response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(result.retryAfterSeconds()));
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType("application/json");
            response.getWriter().write("{\"status\":429,\"error\":\"API rate limit exceeded. Please retry later.\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private String resolveClientIp(HttpServletRequest request) {
        String ip = clientIpResolver.resolveClientIp(request);
        return ip != null ? ip : "unknown";
    }
}
