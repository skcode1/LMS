package com.example.demo.security;

import com.example.demo.entity.PasswordHistory;
import com.example.demo.entity.SecurityAuditEventType;
import com.example.demo.entity.User;
import com.example.demo.repository.PasswordHistoryRepository;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Enforces strong password complexity, email local-part/domain exclusion,
 * configurable blocklist checks, and 5-password reuse history without ever logging
 * plaintext credentials.
 */
@Slf4j
@Component
public class PasswordPolicyValidator {

    private static final int MIN_LENGTH = 12;
    private static final int MAX_LENGTH = 128;
    private static final String SPECIAL_CHARS = "!@#$%^&*()_+-=[]{};':\"|,.<>/?~";
    private static final Set<String> GENERIC_TLDS = Set.of("com", "org", "net", "edu", "gov", "io", "co");
    private static final Set<String> DEFAULT_COMMON_PASSWORDS = Set.of(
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
    private final PasswordHistoryRepository passwordHistoryRepository;
    private final PasswordEncoder passwordEncoder;
    private final Set<String> blockedPasswords;

    @Autowired
    public PasswordPolicyValidator(SecurityAuditService auditService,
                                   PasswordHistoryRepository passwordHistoryRepository,
                                   PasswordEncoder passwordEncoder,
                                   AppSecurityProperties properties,
                                   ResourceLoader resourceLoader) {
        this.auditService = auditService;
        this.passwordHistoryRepository = passwordHistoryRepository;
        this.passwordEncoder = passwordEncoder;
        this.blockedPasswords = loadBlockedPasswords(properties, resourceLoader);
    }

    public void validate(String rawPassword, String email, String ipAddress, String userAgent) {
        String failureReason = checkPolicy(rawPassword, email);
        if (failureReason != null) {
            auditRejected(email, ipAddress, userAgent, failureReason);
            throw new PasswordPolicyException(failureReason);
        }
    }

    public String describeViolation(String rawPassword, String email) {
        return checkPolicy(rawPassword, email);
    }

    public static Set<String> loadBlocklist(String location, ResourceLoader resourceLoader) {
        Set<String> blocklist = new HashSet<>(DEFAULT_COMMON_PASSWORDS);
        if (location == null || location.isBlank() || resourceLoader == null) {
            return Set.copyOf(blocklist);
        }
        Resource resource = resourceLoader.getResource(location);
        if (!resource.exists()) {
            return Set.copyOf(blocklist);
        }
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim().toLowerCase(Locale.ROOT);
                if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                    blocklist.add(trimmed);
                }
            }
        } catch (IOException ex) {
            log.warn("Unable to read password blocklist resource {}: {}", location, ex.getMessage());
        }
        return Set.copyOf(blocklist);
    }

    public static String checkPasswordRules(String password, String email, Set<String> blocklist) {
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
        if (blocklist != null && blocklist.contains(normalizedPassword)) {
            return "Password is too common and cannot be used";
        }

        if (email != null && !email.isBlank()) {
            for (String token : extractDisallowedEmailTokens(email)) {
                if (normalizedPassword.contains(token)) {
                    return "Password must not contain substrings from your email address";
                }
            }
        }

        return null;
    }

    public void validateForUser(User user, String rawPassword, String ipAddress, String userAgent) {
        validate(rawPassword, user.getEmail(), ipAddress, userAgent);

        if (user.getPassword() != null && passwordEncoder.matches(rawPassword, user.getPassword())) {
            String reason = "New password cannot reuse any of your last 5 passwords";
            auditRejected(user.getEmail(), ipAddress, userAgent, reason);
            throw new PasswordPolicyException(reason);
        }

        if (user.getId() != null) {
            List<PasswordHistory> recent = passwordHistoryRepository
                    .findTop5ByUserIdOrderByCreatedAtDescIdDesc(user.getId());
            for (PasswordHistory entry : recent) {
                if (passwordEncoder.matches(rawPassword, entry.getPasswordHash())) {
                    String reason = "New password cannot reuse any of your last 5 passwords";
                    auditRejected(user.getEmail(), ipAddress, userAgent, reason);
                    throw new PasswordPolicyException(reason);
                }
            }
        }
    }

    public void recordPasswordHash(Long userId, String encodedPasswordHash) {
        if (userId == null || encodedPasswordHash == null || encodedPasswordHash.isBlank()) {
            return;
        }
        passwordHistoryRepository.save(new PasswordHistory(userId, encodedPasswordHash));
    }

    public boolean isCompliant(String rawPassword, String email) {
        return checkPolicy(rawPassword, email) == null;
    }

    private void auditRejected(String email, String ipAddress, String userAgent, String failureReason) {
        auditService.record(
                SecurityAuditEventType.PASSWORD_REJECTED,
                email,
                email,
                null,
                null,
                ipAddress,
                userAgent,
                "FAILURE",
                failureReason,
                failureReason
        );
    }

    private String checkPolicy(String password, String email) {
        return checkPasswordRules(password, email, blockedPasswords);
    }

    private static Set<String> extractDisallowedEmailTokens(String email) {
        Set<String> tokens = new LinkedHashSet<>();
        String trimmedEmail = email.trim().toLowerCase(Locale.ROOT);
        int atIdx = trimmedEmail.indexOf('@');
        String localPart = atIdx > 0 ? trimmedEmail.substring(0, atIdx) : trimmedEmail;
        addCandidateTokens(tokens, localPart, "[._+-]");

        if (atIdx >= 0 && atIdx < trimmedEmail.length() - 1) {
            String domain = trimmedEmail.substring(atIdx + 1);
            if (domain.length() >= 3) {
                tokens.add(domain);
            }
            for (String label : domain.split("\\.")) {
                if (label.length() >= 3 && !GENERIC_TLDS.contains(label)) {
                    tokens.add(label);
                    for (String sub : label.split("-")) {
                        if (sub.length() >= 3) {
                            tokens.add(sub);
                        }
                    }
                }
            }
        }
        return tokens;
    }

    private static void addCandidateTokens(Set<String> tokens, String source, String splitRegex) {
        if (source == null || source.isBlank()) {
            return;
        }
        if (source.length() >= 3) {
            tokens.add(source);
        }
        for (String segment : source.split(splitRegex)) {
            if (segment.length() >= 3) {
                tokens.add(segment);
            }
        }
    }

    private Set<String> loadBlockedPasswords(AppSecurityProperties properties, ResourceLoader resourceLoader) {
        String location = properties != null ? properties.getPasswordBlocklistResource() : null;
        return loadBlocklist(location, resourceLoader);
    }

    public static class PasswordPolicyException extends RuntimeException {
        public PasswordPolicyException(String message) {
            super(message);
        }
    }
}
