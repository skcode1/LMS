package com.example.demo.security;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Redis-backed OAuth2 AuthorizationRequest repository.
 *
 * Keys are stored under {@code rl:oauth:authreq:} with a 10-minute TTL.
 * Uses GETDEL semantics (read + delete) so the single-use state token cannot
 * be replayed across multiple browser tabs or by an attacker.
 *
 * Survives multi-tab OAuth flows and Firefox Enhanced Tracking Protection
 * because state is stored server-side rather than in a cookie.
 */
@Component
public class RedisOAuth2AuthorizationRequestRepository
        implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    private static final String PREFIX = "rl:oauth:authreq:";
    private static final Duration TTL = Duration.ofMinutes(10);

    private final StringRedisTemplate redisTemplate;

    public RedisOAuth2AuthorizationRequestRepository(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    private String key(String state) {
        return PREFIX + state;
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(String state) {
        if (state == null || state.isBlank()) {
            return null;
        }
        String raw = redisTemplate.opsForValue().getAndDelete(key(state));
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return OAuth2AuthorizationRequest.serializedRequest()
                    .deserialize(raw);
        } catch (Exception ex) {
            return null;
        }
    }

    @Override
    public void saveAuthorizationRequest(OAuth2AuthorizationRequest authorizationRequest) {
        if (authorizationRequest == null) {
            return;
        }
        String state = authorizationRequest.getState().getValue();
        String serialized = OAuth2AuthorizationRequest.serializedRequest()
                .serialize(authorizationRequest);
        redisTemplate.opsForValue().set(key(state), serialized, TTL);
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(String state) {
        if (state == null || state.isBlank()) {
            return null;
        }
        String raw = redisTemplate.opsForValue().getAndDelete(key(state));
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return OAuth2AuthorizationRequest.serializedRequest()
                    .deserialize(raw);
        } catch (Exception ex) {
            return null;
        }
    }
}
