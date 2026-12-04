package com.example.demo.security;

import com.example.demo.entity.User;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JwtUtilTest {

    private static final String SECRET_V1 = "key-v1-secret-for-testing-only-minimum-32-chars-long";
    private static final String SECRET_V2 = "key-v2-secret-for-testing-only-minimum-32-chars-long";

    @Test
    void generateAndValidateToken() {
        JwtUtil util = new JwtUtil(SECRET_V1, 3600000L);
        String token = util.generateToken("admin@virex.com", "ADMIN");
        assertNotNull(token);

        CustomUserDetails details = new CustomUserDetails(
                new User("admin@virex.com", "pw", User.Role.ADMIN));
        assertEquals("admin@virex.com", util.extractEmail(token));
        assertNotNull(util.extractJti(token));
        assertFalse(util.isTokenExpired(token));
        assertTrue(util.validateToken(token, details));
        assertEquals("ADMIN", util.extractRole(token));
    }

    @Test
    void wrongUserFailsValidation() {
        JwtUtil util = new JwtUtil(SECRET_V1, 3600000L);
        String token = util.generateToken("admin@virex.com", "ADMIN");
        CustomUserDetails details = new CustomUserDetails(
                new User("other@virex.com", "pw", User.Role.CUSTOMER));
        assertFalse(util.validateToken(token, details));
    }

    @Test
    void supportsZeroDowntimeKeyRotationAndRejectsMfaChallengeTokensAsAccessTokens() {
        JwtUtil v1Issuer = new JwtUtil(SECRET_V1, "v1", "", 900000L, 300000L);
        String v1Token = v1Issuer.generateToken("ops@virex.com", "OPERATOR");

        JwtUtil v2Verifier = new JwtUtil(SECRET_V2, "v2", "v1:" + SECRET_V1, 900000L, 300000L);
        String v2Token = v2Verifier.generateToken("ops@virex.com", "OPERATOR");

        CustomUserDetails details = new CustomUserDetails(
                new User("ops@virex.com", "pw", User.Role.OPERATOR));
        assertTrue(v2Verifier.validateToken(v1Token, details));
        assertTrue(v2Verifier.validateToken(v2Token, details));

        JwtUtil retiredV1 = new JwtUtil(SECRET_V2, "v2", "", 900000L, 300000L);
        assertThrows(JwtException.class, () -> retiredV1.extractEmail(v1Token));

        String mfaChallenge = v2Verifier.generateMfaChallengeToken("ops@virex.com");
        assertTrue(v2Verifier.validateMfaChallengeToken(mfaChallenge, "ops@virex.com"));
        assertFalse(v2Verifier.validateToken(mfaChallenge, details));
    }
}
