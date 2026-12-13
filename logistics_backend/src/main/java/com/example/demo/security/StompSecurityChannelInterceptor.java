package com.example.demo.security;

import io.jsonwebtoken.JwtException;
import java.security.Principal;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.lang.NonNull;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.util.AntPathMatcher;

/**
 * Enforces JWT authentication on STOMP CONNECT/STOMP frames and role/ownership
 * authorization on STOMP SUBSCRIBE and SEND frames.
 */
@Slf4j
public class StompSecurityChannelInterceptor implements ChannelInterceptor {

    static final String SESSION_JWT_EXP_ATTR = "jwtExpirationInstant";
    static final String SESSION_JWT_JTI_ATTR = "jwtJti";
    static final String SESSION_JWT_TOKEN_VERSION_ATTR = "jwtTokenVersion";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    private final JwtUtil jwtUtil;
    private final UserDetailsServiceImpl userDetailsService;
    private final TokenRevocationService tokenRevocationService;

    public StompSecurityChannelInterceptor(JwtUtil jwtUtil, UserDetailsServiceImpl userDetailsService) {
        this(jwtUtil, userDetailsService, null);
    }

    public StompSecurityChannelInterceptor(JwtUtil jwtUtil,
                                           UserDetailsServiceImpl userDetailsService,
                                           TokenRevocationService tokenRevocationService) {
        this.jwtUtil = jwtUtil;
        this.userDetailsService = userDetailsService;
        this.tokenRevocationService = tokenRevocationService;
    }

    @Override
    public Message<?> preSend(@NonNull Message<?> message, @NonNull MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        StompCommand command = accessor.getCommand();
        if (StompCommand.CONNECT.equals(command) || StompCommand.STOMP.equals(command)) {
            authenticateConnect(accessor);
        } else if (StompCommand.SUBSCRIBE.equals(command)) {
            authorizeSubscribe(accessor);
        } else if (StompCommand.SEND.equals(command)) {
            authorizeSend(accessor);
        }

        return message;
    }

    private void authenticateConnect(StompHeaderAccessor accessor) {
        String authHeader = accessor.getFirstNativeHeader("Authorization");
        if (authHeader == null) {
            authHeader = accessor.getFirstNativeHeader("authorization");
        }
        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            throw new AccessDeniedException("Missing Bearer authorization header on STOMP CONNECT");
        }

        String token = authHeader.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            throw new AccessDeniedException("Empty Bearer token on STOMP CONNECT");
        }

        try {
            String jti = jwtUtil.extractJti(token);
            if (tokenRevocationService != null && jti != null && tokenRevocationService.isRevoked(jti)) {
                throw new AccessDeniedException("JWT token has been revoked");
            }
            String email = jwtUtil.extractEmail(token);
            if (email == null || email.isBlank()) {
                throw new AccessDeniedException("Invalid JWT subject");
            }

            UserDetails loaded = userDetailsService.loadUserByUsername(email);
            if (!(loaded instanceof CustomUserDetails userDetails)) {
                throw new AccessDeniedException("Unsupported user principal");
            }
            if (!userDetails.isEnabled() || !userDetails.isAccountNonLocked()) {
                throw new AccessDeniedException("User account is disabled or locked");
            }
            if (!jwtUtil.validateToken(token, userDetails)) {
                throw new AccessDeniedException("Invalid or expired JWT token");
            }
            if (jwtUtil.isPasswordChangeOnlyToken(token) || jwtUtil.isMfaSetupOnlyToken(token)) {
                throw new AccessDeniedException("Account setup/rotation required before WebSocket access");
            }

            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
            accessor.setUser(authentication);

            Date expiration = jwtUtil.extractExpiration(token);
            int tokenVersion = jwtUtil.extractTokenVersion(token);
            Map<String, Object> sessionAttrs = accessor.getSessionAttributes();
            if (sessionAttrs != null) {
                if (expiration != null) {
                    sessionAttrs.put(SESSION_JWT_EXP_ATTR, expiration.toInstant());
                }
                if (jti != null && !jti.isBlank()) {
                    sessionAttrs.put(SESSION_JWT_JTI_ATTR, jti);
                }
                sessionAttrs.put(SESSION_JWT_TOKEN_VERSION_ATTR, tokenVersion);
            }

            log.debug("Authenticated STOMP session for user={} role={}", email, userDetails.getRole());
        } catch (RevocationStoreUnavailableException ex) {
            log.error("Rejected STOMP CONNECT because token revocation store is unavailable: {}", ex.getMessage());
            throw new AccessDeniedException("Authentication revocation service temporarily unavailable", ex);
        } catch (JwtException | IllegalArgumentException | UsernameNotFoundException ex) {
            log.warn("Rejected STOMP CONNECT due to invalid token: {}", ex.getMessage());
            throw new AccessDeniedException("Invalid or expired JWT token", ex);
        }
    }

    private void authorizeSubscribe(StompHeaderAccessor accessor) {
        Authentication auth = requireAuthenticated(accessor);
        String destination = validateDestination(accessor.getDestination(), "SUBSCRIBE");

        // User-scoped queues are isolated to the authenticated principal via /user/queue/**.
        if (PATH_MATCHER.match("/user/queue/**", destination)) {
            return;
        }
        if (destination.startsWith("/user/")) {
            throw new AccessDeniedException("Direct subscription to another user's destination is forbidden");
        }

        if (PATH_MATCHER.match("/topic/admin/**", destination)) {
            requireAnyRole(auth, destination, Set.of("ROLE_ADMIN"));
            return;
        }
        if (PATH_MATCHER.match("/topic/operations/**", destination)) {
            requireAnyRole(auth, destination, Set.of("ROLE_ADMIN", "ROLE_OPERATOR"));
            return;
        }
        if (destination.startsWith("/topic/org/")) {
            String callerOrg = resolveOrganizationId(auth);
            String prefix = "/topic/org/" + callerOrg + "/";
            if (!destination.startsWith(prefix)) {
                throw new AccessDeniedException("Cross-organization STOMP subscription denied: " + destination);
            }
            String subPath = destination.substring(prefix.length());
            if ("catalog".equals(subPath)) {
                requireAnyRole(auth, destination, Set.of("ROLE_ADMIN", "ROLE_OPERATOR", "ROLE_CUSTOMER"));
                return;
            }
            requireAnyRole(auth, destination, Set.of("ROLE_ADMIN", "ROLE_OPERATOR"));
            if ("telemetry".equals(subPath)
                    || "shipments".equals(subPath)
                    || "orders".equals(subPath)
                    || PATH_MATCHER.match("shipments/*", subPath)
                    || PATH_MATCHER.match("orders/*", subPath)
                    || PATH_MATCHER.match("operations/**", subPath)) {
                return;
            }
        }

        throw new AccessDeniedException("Subscription destination not authorized: " + destination);
    }

    private void authorizeSend(StompHeaderAccessor accessor) {
        Authentication auth = requireAuthenticated(accessor);
        String destination = validateDestination(accessor.getDestination(), "SEND");

        if (!destination.startsWith("/app/")) {
            throw new AccessDeniedException("Direct client SEND outside /app/** is forbidden");
        }
        if (PATH_MATCHER.match("/app/admin/**", destination)) {
            requireAnyRole(auth, destination, Set.of("ROLE_ADMIN"));
            return;
        }
        if ("/app/telemetry.broadcast".equals(destination)
                || PATH_MATCHER.match("/app/operations/**", destination)) {
            requireAnyRole(auth, destination, Set.of("ROLE_ADMIN", "ROLE_OPERATOR"));
            return;
        }
        if ("/app/telemetry.ping".equals(destination) || "/app/heartbeat".equals(destination)) {
            return;
        }

        throw new AccessDeniedException("Send destination not authorized: " + destination);
    }

    private Authentication requireAuthenticated(StompHeaderAccessor accessor) {
        Principal principal = accessor.getUser();
        if (!(principal instanceof Authentication auth)
                || !auth.isAuthenticated()
                || auth instanceof AnonymousAuthenticationToken) {
            throw new AccessDeniedException("Unauthenticated STOMP session");
        }

        Map<String, Object> sessionAttrs = accessor.getSessionAttributes();
        if (sessionAttrs != null) {
            if (sessionAttrs.get(SESSION_JWT_EXP_ATTR) instanceof Instant exp && Instant.now().isAfter(exp)) {
                throw new AccessDeniedException("STOMP session JWT has expired");
            }
            if (tokenRevocationService != null
                    && sessionAttrs.get(SESSION_JWT_JTI_ATTR) instanceof String jti
                    && !jti.isBlank()
                    && tokenRevocationService.isRevoked(jti)) {
                throw new AccessDeniedException("STOMP session JWT has been revoked");
            }
            if (sessionAttrs.get(SESSION_JWT_TOKEN_VERSION_ATTR) instanceof Integer expectedVersion) {
                UserDetails liveUser = userDetailsService.loadUserByUsername(auth.getName());
                if (!(liveUser instanceof CustomUserDetails customUser)
                        || !customUser.isEnabled()
                        || !customUser.isAccountNonLocked()
                        || customUser.getTokenVersion() != expectedVersion) {
                    throw new AccessDeniedException("STOMP session invalidated after token version change");
                }
            }
        }
        return auth;
    }

    private String resolveOrganizationId(Authentication auth) {
        if (auth.getPrincipal() instanceof CustomUserDetails customUser) {
            return TenantContext.normalizeOrganizationId(customUser.getOrganizationId());
        }
        return TenantContext.DEFAULT_ORGANIZATION_ID;
    }

    private String validateDestination(String destination, String frameType) {
        if (destination == null || destination.isBlank()) {
            throw new AccessDeniedException("Missing destination on STOMP " + frameType);
        }
        if (destination.contains("..") || destination.contains("*") || destination.contains("?")
                || destination.contains("//")) {
            throw new AccessDeniedException("Invalid destination pattern on STOMP " + frameType);
        }
        return destination;
    }

    private void requireAnyRole(Authentication auth, String destination, Set<String> allowedRoles) {
        boolean authorized = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(allowedRoles::contains);
        if (!authorized) {
            log.warn("STOMP access denied for user={} destination={}", auth.getName(), destination);
            throw new AccessDeniedException("Insufficient privileges for destination: " + destination);
        }
    }
}
