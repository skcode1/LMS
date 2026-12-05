package com.example.demo.config;

import com.example.demo.routing.OsrmProperties;
import com.example.demo.security.AppSecurityProperties;
import com.example.demo.security.JwtProperties;
import com.example.demo.security.PasswordPolicyValidator;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

/**
 * Fail-fast startup configuration guard activated for the `prod` profile or whenever
 * `app.security.strict-validation=true`. Collects all secret, database, bootstrap seed,
 * CORS, cookie, and OSRM violations in one pass without ever logging raw secret values.
 */
@Slf4j
@Component
public class ProductionConfigurationValidator implements SmartInitializingSingleton {

    private static final List<String> PLACEHOLDER_TOKENS = List.of(
            "change-me",
            "replace-with",
            "dev-only",
            "dev-local",
            "secret",
            "default",
            "example",
            "virex",
            "password",
            "12345"
    );

    private static final Set<String> DANGEROUS_ACTUATOR_ENDPOINTS = Set.of(
            "*",
            "env",
            "heapdump",
            "threaddump",
            "beans",
            "configprops",
            "shutdown",
            "mappings",
            "loggers",
            "conditions"
    );

    private final Environment environment;
    private final JwtProperties jwtProperties;
    private final AppSecurityProperties appSecurityProperties;
    private final OsrmProperties osrmProperties;
    private final Set<String> passwordBlocklist;

    public ProductionConfigurationValidator(Environment environment,
                                            JwtProperties jwtProperties,
                                            AppSecurityProperties appSecurityProperties,
                                            OsrmProperties osrmProperties,
                                            ResourceLoader resourceLoader) {
        this.environment = environment;
        this.jwtProperties = jwtProperties;
        this.appSecurityProperties = appSecurityProperties;
        this.osrmProperties = osrmProperties;
        this.passwordBlocklist = PasswordPolicyValidator.loadBlocklist(
                appSecurityProperties != null ? appSecurityProperties.getPasswordBlocklistResource() : null,
                resourceLoader);
    }

    @Override
    public void afterSingletonsInstantiated() {
        validateNow();
    }

    public void validateNow() {
        boolean isProd = environment.acceptsProfiles(Profiles.of("prod"));
        boolean strict = isProd || (appSecurityProperties != null && appSecurityProperties.isStrictValidation());

        if (!strict) {
            warnOnDevPublicOsrmDemo();
            return;
        }

        List<String> violations = new ArrayList<>();
        validateJwtSecret(violations);
        validateMfaEncryptionKey(violations);
        validateDatabaseConfig(violations, isProd);
        validateSeedCredentials(violations);
        validateCorsOrigins(violations, isProd);
        validateOsrmEndpoint(violations, isProd);
        validateCookieSecurity(violations);
        validateSwaggerDisabled(violations);
        validateManagementPortIsolation(violations, isProd);
        validateActuatorHealthDetails(violations);
        validateActuatorExposure(violations);

        if (!violations.isEmpty()) {
            String summary = formatViolationSummary(violations);
            log.error("Startup aborted due to {} production configuration violation(s):\n{}",
                    violations.size(), summary);
            throw new IllegalStateException(
                    "Production configuration validation failed (" + violations.size() + " violation(s)):\n"
                            + summary);
        }
    }

    private void warnOnDevPublicOsrmDemo() {
        String osrmUrl = osrmProperties != null ? osrmProperties.getBaseUrl() : null;
        if (osrmUrl != null && osrmUrl.toLowerCase(Locale.ROOT).contains("router.project-osrm.org")) {
            log.warn("OSRM base URL points to public demo server (router.project-osrm.org); "
                    + "strictly for local development only — configure a self-hosted OSRM instance before production.");
        }
    }

    private void validateJwtSecret(List<String> violations) {
        String rawSecret = jwtProperties != null ? jwtProperties.getSecret() : null;
        if (rawSecret == null || rawSecret.isBlank()) {
            violations.add("JWT_SECRET (jwt.secret) must not be blank");
            return;
        }

        String trimmed = rawSecret.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (containsPlaceholder(lower)) {
            violations.add("JWT_SECRET (jwt.secret) contains a known placeholder or insecure keyword");
        }

        byte[] keyBytes = decodeJwtKeyBytes(trimmed);
        if (keyBytes == null) {
            violations.add("JWT_SECRET (jwt.secret) has invalid base64: encoding");
            return;
        }
        if (keyBytes.length < 32) {
            violations.add("JWT_SECRET (jwt.secret) must provide at least 32 bytes (256 bits) of key material");
        }
        if (distinctByteCount(keyBytes) < 8) {
            violations.add("JWT_SECRET (jwt.secret) has insufficient entropy (too few distinct bytes)");
        }
    }

    private void validateMfaEncryptionKey(List<String> violations) {
        String rawKey = appSecurityProperties != null ? appSecurityProperties.getMfaEncryptionKey() : null;
        if (rawKey == null || rawKey.isBlank()) {
            violations.add("MFA_ENCRYPTION_KEY (app.security.mfa-encryption-key) must not be blank");
            return;
        }

        String trimmed = rawKey.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (containsPlaceholder(lower)) {
            violations.add("MFA_ENCRYPTION_KEY (app.security.mfa-encryption-key) contains a placeholder or insecure keyword");
        }

        byte[] decoded = decodeAes256Key(trimmed);
        if (decoded == null || decoded.length != 32) {
            violations.add("MFA_ENCRYPTION_KEY (app.security.mfa-encryption-key) must decode to exactly 32 bytes (256 bits)");
            return;
        }
        if (distinctByteCount(decoded) < 8) {
            violations.add("MFA_ENCRYPTION_KEY (app.security.mfa-encryption-key) has insufficient entropy");
        }
    }

    private void validateDatabaseConfig(List<String> violations, boolean isProd) {
        String url = environment.getProperty("spring.datasource.url", "");
        String username = environment.getProperty("spring.datasource.username", "");
        String password = environment.getProperty("spring.datasource.password", "");

        if (url.isBlank()) {
            violations.add("DB_URL (spring.datasource.url) must not be blank");
        } else if (isProd
                && (appSecurityProperties == null || !appSecurityProperties.isAllowEmbeddedDb())
                && url.toLowerCase(Locale.ROOT).startsWith("jdbc:h2:")) {
            violations.add("DB_URL (spring.datasource.url) must not use embedded H2 in production");
        }
        if (username.isBlank()) {
            violations.add("DB_USERNAME (spring.datasource.username) must not be blank");
        }
        if (password.isBlank()) {
            violations.add("DB_PASSWORD (spring.datasource.password) must not be blank");
        }
    }

    private void validateSeedCredentials(List<String> violations) {
        String adminEmail = environment.getProperty("app.seed.admin-email", "").trim();
        String adminPassword = environment.getProperty("app.seed.admin-password", "");
        String operatorEmail = environment.getProperty("app.seed.operator-email", "").trim();
        String operatorPassword = environment.getProperty("app.seed.operator-password", "");

        if (adminEmail.isBlank()) {
            violations.add("SEED_ADMIN_EMAIL (app.seed.admin-email) must not be blank");
        } else if (!isValidEmailFormat(adminEmail)) {
            violations.add("SEED_ADMIN_EMAIL (app.seed.admin-email) must be a valid email address");
        }

        if (operatorEmail.isBlank()) {
            violations.add("SEED_OPERATOR_EMAIL (app.seed.operator-email) must not be blank");
        } else if (!isValidEmailFormat(operatorEmail)) {
            violations.add("SEED_OPERATOR_EMAIL (app.seed.operator-email) must be a valid email address");
        }

        if (!adminEmail.isBlank() && !operatorEmail.isBlank()
                && adminEmail.equalsIgnoreCase(operatorEmail)) {
            violations.add("SEED_ADMIN_EMAIL and SEED_OPERATOR_EMAIL must be distinct accounts");
        }

        if (adminPassword.isBlank()) {
            violations.add("SEED_ADMIN_PASSWORD (app.seed.admin-password) must not be blank");
        } else {
            String violation = PasswordPolicyValidator.checkPasswordRules(adminPassword, adminEmail, passwordBlocklist);
            if (violation != null) {
                violations.add("SEED_ADMIN_PASSWORD violates password policy: " + violation);
            }
        }

        if (operatorPassword.isBlank()) {
            violations.add("SEED_OPERATOR_PASSWORD (app.seed.operator-password) must not be blank");
        } else {
            String violation = PasswordPolicyValidator.checkPasswordRules(
                    operatorPassword, operatorEmail, passwordBlocklist);
            if (violation != null) {
                violations.add("SEED_OPERATOR_PASSWORD violates password policy: " + violation);
            }
        }
    }

    private void validateCorsOrigins(List<String> violations, boolean isProd) {
        String originsCsv = environment.getProperty("cors.allowed-origins", "");
        List<String> origins = new ArrayList<>();
        for (String entry : originsCsv.split("\\s*,\\s*")) {
            if (!entry.isBlank()) {
                origins.add(entry.trim());
            }
        }
        if (origins.isEmpty()) {
            violations.add("CORS_ALLOWED_ORIGINS (cors.allowed-origins) must specify explicit allowed origins");
            return;
        }
        for (String origin : origins) {
            String lower = origin.toLowerCase(Locale.ROOT);
            if ("*".equals(origin) || lower.contains("*")) {
                violations.add("CORS_ALLOWED_ORIGINS must not contain wildcard '*'");
            }
            if (isProd) {
                if (!lower.startsWith("https://")) {
                    violations.add("CORS_ALLOWED_ORIGINS must use https:// in production (invalid origin=" + origin + ")");
                }
                if (lower.contains("localhost") || lower.contains("127.0.0.1")) {
                    violations.add("CORS_ALLOWED_ORIGINS must not allow localhost or 127.0.0.1 in production");
                }
            }
        }
    }

    private void validateOsrmEndpoint(List<String> violations, boolean isProd) {
        String baseUrl = osrmProperties != null ? osrmProperties.getBaseUrl() : null;
        if (baseUrl == null || baseUrl.isBlank()) {
            violations.add("OSRM_BASE_URL (osrm.base-url) must not be blank");
            return;
        }
        String trimmed = baseUrl.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.contains("router.project-osrm.org")) {
            violations.add("OSRM_BASE_URL (osrm.base-url) must not use public demo server router.project-osrm.org in production");
            return;
        }

        try {
            URI uri = URI.create(trimmed);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null || host.isBlank()) {
                violations.add("OSRM_BASE_URL (osrm.base-url) must be a valid URL with scheme and host");
                return;
            }
            if (isProd && "http".equalsIgnoreCase(scheme) && !isInternalHost(host)) {
                violations.add("OSRM_BASE_URL (osrm.base-url) must use https:// for external hosts in production");
            }
        } catch (IllegalArgumentException ex) {
            violations.add("OSRM_BASE_URL (osrm.base-url) is malformed");
        }
    }

    private void validateCookieSecurity(List<String> violations) {
        Boolean overrideSecure = appSecurityProperties != null && appSecurityProperties.getCookie() != null
                ? appSecurityProperties.getCookie().getSecure()
                : null;
        boolean jwtCookieSecure = jwtProperties != null && jwtProperties.getCookie() != null
                && jwtProperties.getCookie().isSecure();
        boolean effectiveSecure = overrideSecure != null ? overrideSecure : jwtCookieSecure;
        if (!effectiveSecure) {
            violations.add("app.security.cookie.secure / jwt.cookie.secure must be true in production");
        }
    }

    private void validateSwaggerDisabled(List<String> violations) {
        boolean allowAdminSwagger = appSecurityProperties != null && appSecurityProperties.isAllowAdminSwagger();
        boolean swaggerUiEnabled = Boolean.TRUE.equals(
                environment.getProperty("springdoc.swagger-ui.enabled", Boolean.class));
        boolean apiDocsEnabled = Boolean.TRUE.equals(
                environment.getProperty("springdoc.api-docs.enabled", Boolean.class));
        if ((swaggerUiEnabled || apiDocsEnabled) && !allowAdminSwagger) {
            violations.add("springdoc.swagger-ui.enabled and springdoc.api-docs.enabled must be false in "
                    + "production unless app.security.allow-admin-swagger=true");
        }
    }

    private void validateManagementPortIsolation(List<String> violations, boolean isProd) {
        if (!isProd) {
            return;
        }
        String rawMgmtPort = environment.getProperty("management.server.port");
        if (rawMgmtPort == null || rawMgmtPort.isBlank()) {
            violations.add("MANAGEMENT_PORT (management.server.port) must be set to a dedicated internal "
                    + "port in production");
            return;
        }
        Integer mgmtPort = parsePositivePort(rawMgmtPort);
        if (mgmtPort == null) {
            violations.add("MANAGEMENT_PORT (management.server.port) must be a valid port number (1-65535)");
            return;
        }
        Integer serverPort = parsePositivePort(environment.getProperty("server.port"));
        int effectiveServerPort = serverPort != null ? serverPort : 8080;
        if (mgmtPort.equals(effectiveServerPort)) {
            violations.add("management.server.port (" + mgmtPort + ") must not match public server.port ("
                    + effectiveServerPort + ") in production");
        }
    }

    private void validateActuatorHealthDetails(List<String> violations) {
        String showDetails = environment.getProperty("management.endpoint.health.show-details");
        if (showDetails != null && "always".equalsIgnoreCase(showDetails.trim())) {
            violations.add("management.endpoint.health.show-details must not be 'always' in production "
                    + "(use 'when-authorized' or 'never')");
        }
    }

    private void validateActuatorExposure(List<String> violations) {
        Set<String> included = collectIncludedActuatorEndpoints();
        List<String> dangerous = included.stream()
                .filter(DANGEROUS_ACTUATOR_ENDPOINTS::contains)
                .sorted()
                .toList();
        if (!dangerous.isEmpty()) {
            violations.add("management.endpoints.web.exposure.include must not expose sensitive Actuator "
                    + "endpoint(s) in production: " + String.join(", ", dangerous));
        }
    }

    private Set<String> collectIncludedActuatorEndpoints() {
        Set<String> included = new HashSet<>();
        String csv = environment.getProperty("management.endpoints.web.exposure.include");
        if (csv != null && !csv.isBlank()) {
            for (String token : csv.split(",")) {
                String normalized = token.trim().toLowerCase(Locale.ROOT);
                if (!normalized.isEmpty()) {
                    included.add(normalized);
                }
            }
        }
        for (int i = 0; i < 32; i++) {
            String item = environment.getProperty("management.endpoints.web.exposure.include[" + i + "]");
            if (item == null) {
                break;
            }
            String normalized = item.trim().toLowerCase(Locale.ROOT);
            if (!normalized.isEmpty()) {
                included.add(normalized);
            }
        }
        return included;
    }

    private Integer parsePositivePort(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            int port = Integer.parseInt(raw.trim());
            return port >= 1 && port <= 65535 ? port : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private boolean isInternalHost(String host) {
        String lower = host.toLowerCase(Locale.ROOT);
        if (!lower.contains(".")) {
            return true; // Docker / Kubernetes internal single-label service name (e.g., osrm)
        }
        if (lower.endsWith(".internal") || lower.endsWith(".local") || lower.endsWith(".svc.cluster.local")) {
            return true;
        }
        try {
            InetAddress addr = InetAddress.getByName(host);
            return addr.isSiteLocalAddress() || addr.isLoopbackAddress();
        } catch (Exception ex) {
            return false;
        }
    }

    private boolean containsPlaceholder(String lowerValue) {
        for (String token : PLACEHOLDER_TOKENS) {
            if (lowerValue.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private byte[] decodeJwtKeyBytes(String raw) {
        if (raw.startsWith("base64:")) {
            try {
                return Base64.getDecoder().decode(raw.substring("base64:".length()).trim());
            } catch (IllegalArgumentException ex) {
                return null;
            }
        }
        return raw.getBytes(StandardCharsets.UTF_8);
    }

    private byte[] decodeAes256Key(String raw) {
        if (raw.startsWith("base64:")) {
            try {
                return Base64.getDecoder().decode(raw.substring("base64:".length()).trim());
            } catch (IllegalArgumentException ex) {
                return null;
            }
        }
        if (raw.matches("[0-9a-fA-F]{64}")) {
            return HexFormat.of().parseHex(raw);
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(raw);
            if (decoded.length == 32) {
                return decoded;
            }
        } catch (IllegalArgumentException ignored) {
            // Fall through to UTF-8 byte length check
        }
        return raw.getBytes(StandardCharsets.UTF_8);
    }

    private int distinctByteCount(byte[] bytes) {
        Set<Byte> seen = new HashSet<>();
        for (byte b : bytes) {
            seen.add(b);
        }
        return seen.size();
    }

    private boolean isValidEmailFormat(String email) {
        int atIdx = email.indexOf('@');
        return atIdx > 0 && atIdx < email.length() - 1 && !email.contains(" ");
    }

    private String formatViolationSummary(List<String> violations) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < violations.size(); i++) {
            sb.append("  ").append(i + 1).append(". ").append(violations.get(i));
            if (i < violations.size() - 1) {
                sb.append('\n');
            }
        }
        return sb.toString();
    }
}
