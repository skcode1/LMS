package com.example.demo.security;

import com.example.demo.entity.User;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StompSecurityChannelInterceptorTest {

    private JwtUtil jwtUtil;
    private UserDetailsServiceImpl userDetailsService;
    private StompSecurityChannelInterceptor interceptor;
    private MessageChannel channel;

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil("test-secret-key-for-testing-only-minimum-32-chars-long", 3600000L);
        userDetailsService = mock(UserDetailsServiceImpl.class);
        interceptor = new StompSecurityChannelInterceptor(jwtUtil, userDetailsService);
        channel = mock(MessageChannel.class);
    }

    private CustomUserDetails userDetails(String email, User.Role role, boolean enabled) {
        User user = new User(email, "encoded-pw", role);
        user.setEnabled(enabled);
        return new CustomUserDetails(user);
    }

    private Message<byte[]> frame(StompCommand command,
                                  String authHeader,
                                  String destination,
                                  UsernamePasswordAuthenticationToken user,
                                  Map<String, Object> sessionAttrs) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        accessor.setLeaveMutable(true);
        if (authHeader != null) {
            accessor.addNativeHeader("Authorization", authHeader);
        }
        if (destination != null) {
            accessor.setDestination(destination);
        }
        if (user != null) {
            accessor.setUser(user);
        }
        accessor.setSessionAttributes(sessionAttrs != null ? sessionAttrs : new HashMap<>());
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    @Test
    void connectWithoutAuthorizationHeaderIsRejected() {
        Message<byte[]> msg = frame(StompCommand.CONNECT, null, null, null, null);
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(msg, channel));
    }

    @Test
    void connectWithInvalidJwtIsRejected() {
        Message<byte[]> msg = frame(StompCommand.CONNECT, "Bearer invalid.jwt.token", null, null, null);
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(msg, channel));
    }

    @Test
    void connectWithDisabledUserIsRejected() {
        CustomUserDetails disabled = userDetails("disabled@virex.com", User.Role.OPERATOR, false);
        when(userDetailsService.loadUserByUsername("disabled@virex.com")).thenReturn(disabled);
        String token = jwtUtil.generateToken("disabled@virex.com", "OPERATOR");

        Message<byte[]> msg = frame(StompCommand.CONNECT, "Bearer " + token, null, null, null);
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(msg, channel));
    }

    @Test
    void connectWithUnknownUserIsRejected() {
        when(userDetailsService.loadUserByUsername("ghost@virex.com"))
                .thenThrow(new UsernameNotFoundException("not found"));
        String token = jwtUtil.generateToken("ghost@virex.com", "CUSTOMER");

        Message<byte[]> msg = frame(StompCommand.CONNECT, "Bearer " + token, null, null, null);
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(msg, channel));
    }

    @Test
    void connectWithValidJwtAttachesAuthenticatedPrincipal() {
        CustomUserDetails details = userDetails("operator@virex.com", User.Role.OPERATOR, true);
        when(userDetailsService.loadUserByUsername("operator@virex.com")).thenReturn(details);
        String token = jwtUtil.generateToken("operator@virex.com", "OPERATOR");

        Map<String, Object> attrs = new HashMap<>();
        Message<byte[]> msg = frame(StompCommand.CONNECT, "Bearer " + token, null, null, attrs);

        Message<?> result = interceptor.preSend(msg, channel);
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(result);
        assertNotNull(accessor.getUser());
        assertEquals("operator@virex.com", accessor.getUser().getName());
        assertTrue(attrs.get(StompSecurityChannelInterceptor.SESSION_JWT_EXP_ATTR) instanceof Instant);
    }

    @Test
    void connectWithPasswordChangeOnlyOrMismatchedTokenVersionOrRevokedJtiIsRejected() {
        CustomUserDetails details = userDetails("operator@virex.com", User.Role.OPERATOR, true);
        when(userDetailsService.loadUserByUsername("operator@virex.com")).thenReturn(details);

        String pwdChangeOnly = jwtUtil.generateToken("operator@virex.com", "OPERATOR", 0, true);
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(
                frame(StompCommand.CONNECT, "Bearer " + pwdChangeOnly, null, null, null), channel));

        details.getUser().setTokenVersion(2);
        String staleVersionToken = jwtUtil.generateToken("operator@virex.com", "OPERATOR", 1, false);
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(
                frame(StompCommand.CONNECT, "Bearer " + staleVersionToken, null, null, null), channel));

        TokenRevocationService revocationService = mock(TokenRevocationService.class);
        StompSecurityChannelInterceptor revokingInterceptor =
                new StompSecurityChannelInterceptor(jwtUtil, userDetailsService, revocationService);
        String currentToken = jwtUtil.generateToken("operator@virex.com", "OPERATOR", 2, false);
        when(revocationService.isRevoked(jwtUtil.extractJti(currentToken))).thenReturn(true);
        assertThrows(AccessDeniedException.class, () -> revokingInterceptor.preSend(
                frame(StompCommand.CONNECT, "Bearer " + currentToken, null, null, null), channel));
    }

    @Test
    void subscribeWithoutPrincipalIsRejected() {
        Message<byte[]> msg = frame(StompCommand.SUBSCRIBE, null, "/topic/telemetry", null, null);
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(msg, channel));
    }

    @Test
    void subscribeRoleBasedTopicAuthorizationIsEnforced() {
        CustomUserDetails customer = userDetails("cust@virex.com", User.Role.CUSTOMER, true);
        UsernamePasswordAuthenticationToken customerAuth =
                new UsernamePasswordAuthenticationToken(customer, null, customer.getAuthorities());

        CustomUserDetails operator = userDetails("op@virex.com", User.Role.OPERATOR, true);
        UsernamePasswordAuthenticationToken operatorAuth =
                new UsernamePasswordAuthenticationToken(operator, null, operator.getAuthorities());

        CustomUserDetails admin = userDetails("admin@virex.com", User.Role.ADMIN, true);
        UsernamePasswordAuthenticationToken adminAuth =
                new UsernamePasswordAuthenticationToken(admin, null, admin.getAuthorities());

        // Customer allowed ONLY on own user queue; blocked from global telemetry, operations, admin, and org topics
        assertDoesNotThrow(() -> interceptor.preSend(
                frame(StompCommand.SUBSCRIBE, null, "/user/queue/notifications", customerAuth, null), channel));
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(
                frame(StompCommand.SUBSCRIBE, null, "/topic/telemetry", customerAuth, null), channel));
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(
                frame(StompCommand.SUBSCRIBE, null, "/topic/org/DEFAULT/telemetry", customerAuth, null), channel));

        // Customer blocked from operations and admin topics, wildcard bypass, and other users' queues
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(
                frame(StompCommand.SUBSCRIBE, null, "/topic/operations/alerts", customerAuth, null), channel));
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(
                frame(StompCommand.SUBSCRIBE, null, "/topic/admin/audit", customerAuth, null), channel));
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(
                frame(StompCommand.SUBSCRIBE, null, "/topic/*", customerAuth, null), channel));
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(
                frame(StompCommand.SUBSCRIBE, null, "/user/admin@virex.com/queue/notifications", customerAuth, null), channel));

        // Operator allowed on own org telemetry & operations, blocked on cross-org and admin
        assertDoesNotThrow(() -> interceptor.preSend(
                frame(StompCommand.SUBSCRIBE, null, "/topic/org/DEFAULT/telemetry", operatorAuth, null), channel));
        assertDoesNotThrow(() -> interceptor.preSend(
                frame(StompCommand.SUBSCRIBE, null, "/topic/operations/alerts", operatorAuth, null), channel));
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(
                frame(StompCommand.SUBSCRIBE, null, "/topic/org/OTHER/telemetry", operatorAuth, null), channel));
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(
                frame(StompCommand.SUBSCRIBE, null, "/topic/admin/audit", operatorAuth, null), channel));

        // Admin allowed on admin topics
        assertDoesNotThrow(() -> interceptor.preSend(
                frame(StompCommand.SUBSCRIBE, null, "/topic/admin/audit", adminAuth, null), channel));
    }

    @Test
    void sendAuthorizationAndExpiredSessionChecksAreEnforced() {
        CustomUserDetails customer = userDetails("cust@virex.com", User.Role.CUSTOMER, true);
        UsernamePasswordAuthenticationToken customerAuth =
                new UsernamePasswordAuthenticationToken(customer, null, customer.getAuthorities());

        // Direct SEND to /topic/** is blocked
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(
                frame(StompCommand.SEND, null, "/topic/telemetry", customerAuth, null), channel));

        // Customer cannot broadcast telemetry
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(
                frame(StompCommand.SEND, null, "/app/telemetry.broadcast", customerAuth, null), channel));

        // Customer can ping
        assertDoesNotThrow(() -> interceptor.preSend(
                frame(StompCommand.SEND, null, "/app/telemetry.ping", customerAuth, null), channel));

        // Expired session token is rejected on subsequent SUBSCRIBE/SEND
        Map<String, Object> expiredAttrs = new HashMap<>();
        expiredAttrs.put(StompSecurityChannelInterceptor.SESSION_JWT_EXP_ATTR,
                Date.from(Instant.now().minusSeconds(60)).toInstant());
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(
                frame(StompCommand.SUBSCRIBE, null, "/user/queue/notifications", customerAuth, expiredAttrs), channel));

        // Incremented user tokenVersion invalidates subsequent SUBSCRIBE/SEND
        CustomUserDetails operator = userDetails("op-rot@virex.com", User.Role.OPERATOR, true);
        when(userDetailsService.loadUserByUsername("op-rot@virex.com")).thenReturn(operator);
        String token = jwtUtil.generateToken("op-rot@virex.com", "OPERATOR", 0, false);
        Map<String, Object> attrs = new HashMap<>();
        Message<?> connected = interceptor.preSend(
                frame(StompCommand.CONNECT, "Bearer " + token, null, null, attrs), channel);
        UsernamePasswordAuthenticationToken liveAuth =
                (UsernamePasswordAuthenticationToken) StompHeaderAccessor.wrap(connected).getUser();

        operator.getUser().setTokenVersion(1);
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(
                frame(StompCommand.SUBSCRIBE, null, "/topic/org/DEFAULT/telemetry", liveAuth, attrs), channel));
    }
}
