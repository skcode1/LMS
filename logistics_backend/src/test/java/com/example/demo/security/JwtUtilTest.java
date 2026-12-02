package com.example.demo.security;

import com.example.demo.entity.User;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JwtUtilTest {

    @Test
    void generateAndValidateToken() {
        JwtUtil util = new JwtUtil(
                "test-secret-key-for-testing-only-minimum-32-chars-long", 3600000L);
        String token = util.generateToken("admin@virex.com", "ADMIN");
        assertNotNull(token);

        CustomUserDetails details = new CustomUserDetails(
                new User("admin@virex.com", "pw", User.Role.ADMIN));
        assertEquals("admin@virex.com", util.extractEmail(token));
        assertFalse(util.isTokenExpired(token));
        assertTrue(util.validateToken(token, details));
        assertEquals("ADMIN", util.extractRole(token));
    }

    @Test
    void wrongUserFailsValidation() {
        JwtUtil util = new JwtUtil(
                "test-secret-key-for-testing-only-minimum-32-chars-long", 3600000L);
        String token = util.generateToken("admin@virex.com", "ADMIN");
        CustomUserDetails details = new CustomUserDetails(
                new User("other@virex.com", "pw", User.Role.CUSTOMER));
        assertFalse(util.validateToken(token, details));
    }
}
