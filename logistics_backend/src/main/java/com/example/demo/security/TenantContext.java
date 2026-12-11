package com.example.demo.security;

import java.util.Locale;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Resolves and normalizes the active tenant organization identifier from the authenticated security context.
 */
public final class TenantContext {

    public static final String DEFAULT_ORGANIZATION_ID = "DEFAULT";

    private TenantContext() {
    }

    public static String normalizeOrganizationId(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT_ORGANIZATION_ID;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (!normalized.matches("^[A-Z0-9][A-Z0-9_-]{0,63}$")) {
            throw new IllegalArgumentException("Invalid organizationId format");
        }
        return normalized;
    }

    public static String resolveCurrentOrganizationId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return DEFAULT_ORGANIZATION_ID;
        }
        Object principal = auth.getPrincipal();
        if (principal instanceof CustomUserDetails customUser) {
            return normalizeOrganizationId(customUser.getOrganizationId());
        }
        return DEFAULT_ORGANIZATION_ID;
    }

    public static CustomUserDetails resolveCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return null;
        }
        Object principal = auth.getPrincipal();
        if (principal instanceof CustomUserDetails customUser) {
            return customUser;
        }
        return null;
    }

    public static void assertSameOrganization(String resourceOrganizationId, String resourceLabel) {
        String currentOrg = resolveCurrentOrganizationId();
        String resourceOrg = normalizeOrganizationId(resourceOrganizationId);
        if (!currentOrg.equals(resourceOrg)) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "Cross-organization access denied for " + resourceLabel);
        }
    }
}
