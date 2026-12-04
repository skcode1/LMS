package com.example.demo.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwsHeader;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.Locator;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Base64;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Multi-key JWT utility supporting zero-downtime key rotation via `kid` headers,
 * per-token `jti` identifiers for revocation, and strict separation between
 * full access JWTs and short-lived MFA challenge tokens.
 */
@Component
public class JwtUtil {

    public static final String TOKEN_USE_ACCESS = "access";
    public static final String TOKEN_USE_MFA_CHALLENGE = "mfa_challenge";

    private final String activeKeyId;
    private final SecretKey activeSigningKey;
    private final Map<String, SecretKey> verificationKeys;
    private final long accessExpirationMs;
    private final long mfaChallengeExpirationMs;

    @Autowired
    public JwtUtil(JwtProperties jwtProperties) {
        this(
                jwtProperties.getSecret(),
                jwtProperties.getActiveKeyId(),
                jwtProperties.getPreviousKeys(),
                jwtProperties.getAccessExpirationMs() > 0
                        ? jwtProperties.getAccessExpirationMs()
                        : jwtProperties.getExpiration(),
                jwtProperties.getMfaChallengeExpirationMs() > 0
                        ? jwtProperties.getMfaChallengeExpirationMs()
                        : 300000L
        );
    }

    public JwtUtil(String secret, long accessExpirationMs) {
        this(secret, "v1", "", accessExpirationMs, 300000L);
    }

    public JwtUtil(String activeSecret,
                   String activeKeyId,
                   String previousKeysCsv,
                   long accessExpirationMs,
                   long mfaChallengeExpirationMs) {
        if (activeSecret == null || activeSecret.isBlank()) {
            throw new IllegalArgumentException("jwt.secret must not be blank");
        }
        String resolvedKeyId = (activeKeyId == null || activeKeyId.isBlank()) ? "v1" : activeKeyId.trim();
        this.activeKeyId = resolvedKeyId;
        this.activeSigningKey = decodeKey(activeSecret);
        this.accessExpirationMs = accessExpirationMs;
        this.mfaChallengeExpirationMs = mfaChallengeExpirationMs;

        Map<String, SecretKey> keyRing = new LinkedHashMap<>();
        keyRing.put(resolvedKeyId, this.activeSigningKey);
        if (previousKeysCsv != null && !previousKeysCsv.isBlank()) {
            for (String entry : previousKeysCsv.split("\\s*,\\s*")) {
                if (entry.isBlank()) {
                    continue;
                }
                int colonIdx = entry.indexOf(':');
                if (colonIdx <= 0 || colonIdx == entry.length() - 1) {
                    throw new IllegalArgumentException(
                            "Invalid jwt.previous-keys entry (expected kid:secret)");
                }
                String kid = entry.substring(0, colonIdx).trim();
                String rawSecret = entry.substring(colonIdx + 1).trim();
                keyRing.putIfAbsent(kid, decodeKey(rawSecret));
            }
        }
        this.verificationKeys = Collections.unmodifiableMap(keyRing);
    }

    public long getAccessExpirationMs() {
        return accessExpirationMs;
    }

    public long getMfaChallengeExpirationMs() {
        return mfaChallengeExpirationMs;
    }

    public String getActiveKeyId() {
        return activeKeyId;
    }

    public String generateToken(String email, String role) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + accessExpirationMs);
        return Jwts.builder()
                .header().keyId(activeKeyId).and()
                .id(UUID.randomUUID().toString())
                .subject(email)
                .claim("role", role)
                .claim("token_use", TOKEN_USE_ACCESS)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(activeSigningKey, Jwts.SIG.HS256)
                .compact();
    }

    public String generateMfaChallengeToken(String email) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + mfaChallengeExpirationMs);
        return Jwts.builder()
                .header().keyId(activeKeyId).and()
                .id(UUID.randomUUID().toString())
                .subject(email)
                .claim("token_use", TOKEN_USE_MFA_CHALLENGE)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(activeSigningKey, Jwts.SIG.HS256)
                .compact();
    }

    public String extractEmail(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    public String extractRole(String token) {
        Claims claims = extractAllClaims(token);
        return String.valueOf(claims.get("role"));
    }

    public String extractJti(String token) {
        return extractClaim(token, Claims::getId);
    }

    public String extractTokenUse(String token) {
        Claims claims = extractAllClaims(token);
        Object tokenUse = claims.get("token_use");
        return tokenUse != null ? String.valueOf(tokenUse) : TOKEN_USE_ACCESS;
    }

    public Date extractExpiration(String token) {
        return extractClaim(token, Claims::getExpiration);
    }

    public <T> T extractClaim(String token, java.util.function.Function<Claims, T> claimsResolver) {
        final Claims claims = extractAllClaims(token);
        return claimsResolver.apply(claims);
    }

    private Claims extractAllClaims(String token) {
        Locator<Key> keyLocator = header -> {
            if (header instanceof JwsHeader jwsHeader) {
                String kid = jwsHeader.getKeyId();
                if (kid != null && !kid.isBlank()) {
                    SecretKey match = verificationKeys.get(kid);
                    if (match == null) {
                        throw new JwtException("Unknown JWT key identifier: " + kid);
                    }
                    return match;
                }
            }
            return activeSigningKey;
        };

        return Jwts.parser()
                .keyLocator(keyLocator)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public boolean isTokenExpired(String token) {
        return extractExpiration(token).before(new Date());
    }

    public boolean validateToken(String token, CustomUserDetails userDetails) {
        final String email = extractEmail(token);
        final String tokenUse = extractTokenUse(token);
        return !TOKEN_USE_MFA_CHALLENGE.equals(tokenUse)
                && email.equals(userDetails.getUsername())
                && !isTokenExpired(token);
    }

    public boolean validateMfaChallengeToken(String token, String expectedEmail) {
        Claims claims = extractAllClaims(token);
        Object tokenUse = claims.get("token_use");
        return TOKEN_USE_MFA_CHALLENGE.equals(tokenUse)
                && claims.getSubject() != null
                && (expectedEmail == null || expectedEmail.equals(claims.getSubject()))
                && claims.getExpiration() != null
                && claims.getExpiration().after(new Date());
    }

    private static SecretKey decodeKey(String secret) {
        String trimmed = secret.trim();
        byte[] keyBytes;
        if (trimmed.startsWith("base64:")) {
            keyBytes = Base64.getDecoder().decode(trimmed.substring("base64:".length()).trim());
        } else {
            keyBytes = trimmed.getBytes(StandardCharsets.UTF_8);
        }
        return Keys.hmacShaKeyFor(keyBytes);
    }
}
