package com.example.demo.security;

import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Enforces strong password complexity, email substring exclusion, and common/breached
 * password blocklist checks without ever logging plaintext credentials.
 */
@Component
public class PasswordPolicyValidator {

    private static final int MIN_LENGTH = 12;
    private static final int MAX_LENGTH = 128;
    private static final String SPECIAL_CHARS = "!@#$%^&*()_+-=[]{};':\"|,.<>/?~";
    private static final Set<String> COMMON_PASSWORDS = Set.of(
            "password123!",
            "password1234!",
            "p@ssword1234",
            "admin@123456",
            "welcome@2026",
            "welcome@2025",
            "qwerty12345!",
            "changeme123!",
            "letmein1234!",
            "logistics@123",
            "virex@123456",
            "1234567890!a"
    );

    private final SecurityAuditService auditService;

    public PasswordPolicyValidator(SecurityAuditService auditService) {
        this.auditService = auditService;
    }

    public void validate(String rawPassword, String email, String ipAddress, String userAgent) {
        String failureReason = checkPolicy(rawPassword, email);
        if (failureReason != null) {
            auditService.record(
                    "PASSWORD_REJECTED",
                    email,
                    email,
                    ipAddress,
                    userAgent,
                    "FAILURE",
                    failureReason
            );
            throw new PasswordPolicyException(failureReason);
        }
    }

    private String checkPolicy(String password, String email) {
        if (password == null || password.length() < MIN_LENGTH || password.length() > MAX_LENGTH) {
            return "Password must be between " + MIN_LENGTH + " and " + MAX_LENGTH + " characters long";
        }

        boolean hasUpper = false;
        boolean hasLower = false;
        boolean hasDigit = false;
        boolean hasSpecial = false;

        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (Character.isUpperCase(c)) {
                hasUpper = true;
            } else if (Character.isLowerCase(c)) {
                hasLower = true;
            } else if (Character.isDigit(c)) {
                hasDigit = true;
            } else if (SPECIAL_CHARS.indexOf(c) >= 0) {
                hasSpecial = true;
            }
        }

        if (!hasUpper || !hasLower || !hasDigit || !hasSpecial) {
            return "Password must include uppercase, lowercase, digit, and special character";
        }

        String normalizedPassword = password.toLowerCase(Locale.ROOT);
        if (COMMON_PASSWORDS.contains(normalizedPassword)) {
            return "Password is too common and cannot be used";
        }

        if (email != null && !email.isBlank()) {
            String trimmedEmail = email.trim().toLowerCase(Locale.ROOT);
            int atIdx = trimmedEmail.indexOf('@');
            String localPart = atIdx > 0 ? trimmedEmail.substring(0, atIdx) : trimmedEmail;
            if (localPart.length() >= 3 && normalizedPassword.contains(localPart)) {
                return "Password must not contain your email or username";
            }
        }

        return null;
    }

    public static class PasswordPolicyException extends RuntimeException {
        public PasswordPolicyException(String message) {
            super(message);
        }
    }
}
