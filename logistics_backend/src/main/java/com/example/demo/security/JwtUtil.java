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
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import com.example.demo.config.ProductionConfigurationValidator;

/**
 * Multi-key JWT utility supporting zero-downtime key rotation via `kid` headers,
 * per-token `jti` identifiers for revocation, and strict separation between
 * full access JWTs and short-lived MFA challenge tokens.
 */
@Component
public class JwtUtil {

    public static final String TOKEN_USE_ACCESS = "access";
    public static final String TOKEN_USE_MFA_CHALLENGE = "mfa_challenge";
    public static final String TOKEN_USE_PASSWORD_CHANGE_ONLY = "password_change_only";
    public static final String TOKEN_USE_MFA_SETUP_ONLY = "mfa_setup_only";
    public static final String ISSUER = "virex-logi";
    public static final String AUDIENCE = "virex-logi-api";

    private final String activeKeyId;
    private final SecretKey activeSigningKey;
    private final Map<String, SecretKey> verificationKeys;
    private final long accessExpirationMs;
    private final long mfaChallengeExpirationMs;

    @Autowired
    public JwtUtil(JwtProperties jwtProperties,
                   ObjectProvider<ProductionConfigurationValidator> productionValidatorProvider) {
        this(
                runValidatorAndExtractSecret(jwtProperties, productionValidatorProvider),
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

    private static String runValidatorAndExtractSecret(
            JwtProperties jwtProperties,
            ObjectProvider<ProductionConfigurationValidator> productionValidatorProvider) {
        if (productionValidatorProvider != null) {
            productionValidatorProvider.ifAvailable(ProductionConfigurationValidator::validateNow);
        }
        return jwtProperties.getSecret();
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
        return generateToken(email, role, 0, false);
    }

    public String generateToken(String email, String role, int tokenVersion) {
        return generateToken(email, role, tokenVersion, false);
    }

    public String generateToken(String email, String role, int tokenVersion, boolean passwordExpired) {
        return generateToken(email, role, tokenVersion, passwordExpired, TenantContext.DEFAULT_ORGANIZATION_ID);
    }

    public String generateToken(String email, String role, int tokenVersion, boolean passwordExpired,
                                String organizationId) {
        return generateToken(
                email,
                role,
                tokenVersion,
                passwordExpired ? TOKEN_USE_PASSWORD_CHANGE_ONLY : TOKEN_USE_ACCESS,
                organizationId
        );
    }

    public String generateMfaSetupToken(String email, String role, int tokenVersion, String organizationId) {
        return generateToken(email, role, tokenVersion, TOKEN_USE_MFA_SETUP_ONLY, organizationId);
    }

    private String generateToken(String email, String role, int tokenVersion, String tokenUse,
                                 String organizationId) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + accessExpirationMs);
        String resolvedOrg = TenantContext.normalizeOrganizationId(organizationId);
        return Jwts.builder()
                .header().keyId(activeKeyId).and()
                .id(UUID.randomUUID().toString())
                .issuer(ISSUER)
                .audience().add(AUDIENCE).and()
                .subject(email)
                .claim("role", role)
                .claim("org", resolvedOrg)
                .claim("tokenVersion", tokenVersion)
                .claim("token_use", tokenUse)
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
                .issuer(ISSUER)
                .audience().add(AUDIENCE).and()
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

    public String extractOrganizationId(String token) {
        Claims claims = extractAllClaims(token);
        Object org = claims.get("org");
        return org != null ? TenantContext.normalizeOrganizationId(String.valueOf(org))
                : TenantContext.DEFAULT_ORGANIZATION_ID;
    }

    public String extractJti(String token) {
        return extractClaim(token, Claims::getId);
    }

    public String extractTokenUse(String token) {
        Claims claims = extractAllClaims(token);
        Object tokenUse = claims.get("token_use");
        return tokenUse != null ? String.valueOf(tokenUse) : TOKEN_USE_ACCESS;
    }

    public int extractTokenVersion(String token) {
        Claims claims = extractAllClaims(token);
        Object raw = claims.get("tokenVersion");
        if (raw instanceof Number num) {
            return num.intValue();
        }
        if (raw instanceof String str && !str.isBlank()) {
            return Integer.parseInt(str);
        }
        return 0;
    }

    public boolean isPasswordChangeOnlyToken(String token) {
        return TOKEN_USE_PASSWORD_CHANGE_ONLY.equals(extractTokenUse(token));
    }

    public boolean isMfaSetupOnlyToken(String token) {
        return TOKEN_USE_MFA_SETUP_ONLY.equals(extractTokenUse(token));
    }

    public Date extractExpiration(String token) {
        return extractClaim(token, Claims::getExpiration);
    }

    public Date extractIssuedAt(String token) {
        return extractClaim(token, Claims::getIssuedAt);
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
                .requireIssuer(ISSUER)
                .requireAudience(AUDIENCE)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public boolean isTokenExpired(String token) {
        return extractExpiration(token).before(new Date());
    }

    public boolean validateToken(String token, CustomUserDetails userDetails) {
        final String email = extractEmail(token);
        final String jti = extractJti(token);
        final String tokenUse = extractTokenUse(token);
        final int tokenVersion = extractTokenVersion(token);
        final String tokenOrg = extractOrganizationId(token);
        return jti != null && !jti.isBlank()
                && !TOKEN_USE_MFA_CHALLENGE.equals(tokenUse)
                && email.equals(userDetails.getUsername())
                && tokenVersion == userDetails.getTokenVersion()
                && tokenOrg.equals(userDetails.getOrganizationId())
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
