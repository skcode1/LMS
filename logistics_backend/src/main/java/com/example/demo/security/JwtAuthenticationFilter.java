package com.example.demo.security;

import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final UserDetailsServiceImpl userDetailsService;
    private final TokenRevocationService tokenRevocationService;

    public JwtAuthenticationFilter(JwtUtil jwtUtil, UserDetailsServiceImpl userDetailsService) {
        this(jwtUtil, userDetailsService, null);
    }

    public JwtAuthenticationFilter(JwtUtil jwtUtil,
                                   UserDetailsServiceImpl userDetailsService,
                                   TokenRevocationService tokenRevocationService) {
        this.jwtUtil = jwtUtil;
        this.userDetailsService = userDetailsService;
        this.tokenRevocationService = tokenRevocationService;
    }

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        String path = request.getRequestURI();
        return path != null && (path.startsWith("/oauth2/") || path.startsWith("/login/oauth2/"));
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain)
            throws ServletException, IOException {
        String path = request.getRequestURI();

        // OAuth2 authorization and callback endpoints must never be blocked by JWT validation.
        // They are handled by Spring Security's OAuth2 filters and the redirect endpoints.
        if (path != null && (path.startsWith("/oauth2/") || path.startsWith("/login/oauth2/"))) {
            filterChain.doFilter(request, response);
            return;
        }

        final String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        final String jwt = authHeader.substring(7).trim();
        if (jwt.isEmpty()) {
            rejectInvalidBearerIfProtected(request, response, filterChain);
            return;
        }

        try {
            String jti = jwtUtil.extractJti(jwt);
            if (tokenRevocationService != null && jti != null && tokenRevocationService.isRevoked(jti)) {
                rejectInvalidBearerIfProtected(request, response, filterChain);
                return;
            }

            String userEmail = jwtUtil.extractEmail(jwt);
            if (userEmail != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                UserDetails userDetails = this.userDetailsService.loadUserByUsername(userEmail);
                CustomUserDetails customUser = (CustomUserDetails) userDetails;
                if (customUser.isEnabled()
                        && customUser.isAccountNonLocked()
                        && jwtUtil.validateToken(jwt, customUser)) {
                    boolean passwordChangeOnly = jwtUtil.isPasswordChangeOnlyToken(jwt);
                    boolean mfaSetupOnly = jwtUtil.isMfaSetupOnlyToken(jwt);
                    if (passwordChangeOnly && !isPasswordRotationPath(request.getRequestURI())) {
                        SecurityContextHolder.clearContext();
                        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                        response.setContentType("application/json");
                        response.getWriter().write(
                                "{\"error\":\"Password change required before accessing this resource\",\"code\":\"PASSWORD_EXPIRED\"}");
                        return;
                    }
                    if (mfaSetupOnly && !isMfaSetupPath(request.getRequestURI())) {
                        SecurityContextHolder.clearContext();
                        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                        response.setContentType("application/json");
                        response.getWriter().write(
                                "{\"error\":\"MFA enrollment required for privileged roles\",\"code\":\"MFA_ENROLLMENT_REQUIRED\"}");
                        return;
                    }
                    var authorities = (passwordChangeOnly || mfaSetupOnly)
                            ? Collections.singletonList(new SimpleGrantedAuthority(
                                    passwordChangeOnly ? "ROLE_PASSWORD_CHANGE_ONLY" : "ROLE_MFA_SETUP_ONLY"))
                            : customUser.getAuthorities();
                    UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                            customUser, null, authorities);
                    authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authToken);
                } else {
                    rejectInvalidBearerIfProtected(request, response, filterChain);
                    return;
                }
            }
        } catch (RevocationStoreUnavailableException ex) {
            SecurityContextHolder.clearContext();
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setContentType("application/json");
            response.getWriter().write(
                    "{\"error\":\"Authentication revocation service temporarily unavailable\",\"code\":\"REVOCATION_STORE_UNAVAILABLE\"}");
            return;
        } catch (JwtException | IllegalArgumentException | UsernameNotFoundException ex) {
            rejectInvalidBearerIfProtected(request, response, filterChain);
            return;
        }

        filterChain.doFilter(request, response);
    }

    private void rejectInvalidBearerIfProtected(HttpServletRequest request,
                                                HttpServletResponse response,
                                                FilterChain filterChain)
            throws IOException, ServletException {
        SecurityContextHolder.clearContext();
        String path = request.getRequestURI();
        if (path != null && (path.equals("/api/auth/login")
                || path.equals("/api/auth/register")
                || path.equals("/api/auth/refresh")
                || path.equals("/api/auth/logout")
                || path.equals("/api/auth/mfa/verify")
                || path.equals("/api/auth/oauth/exchange"))) {
            filterChain.doFilter(request, response);
            return;
        }
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"Access token expired, revoked, or invalid\"}");
    }

    private boolean isPasswordRotationPath(String path) {
        return "/api/auth/change-password".equals(path)
                || "/api/auth/set-initial-password".equals(path)
                || "/api/auth/me".equals(path)
                || "/api/auth/logout".equals(path)
                || "/api/auth/logout-all".equals(path);
    }

    private boolean isMfaSetupPath(String path) {
        return "/api/auth/mfa/setup".equals(path)
                || "/api/auth/mfa/enable".equals(path)
                || "/api/auth/mfa/status".equals(path)
                || "/api/auth/me".equals(path)
                || "/api/auth/logout".equals(path)
                || "/api/auth/logout-all".equals(path);
    }
}
