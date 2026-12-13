package com.example.demo.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.annotation.Validated;

@Configuration
@ConfigurationProperties(prefix = "app.security")
@Validated
public class AppSecurityProperties {

    private boolean strictValidation = false;
    private boolean allowEmbeddedDb = false;
    private int passwordMaxAgeDays = 90;
    private int customerPasswordMaxAgeDays = 90;
    private String passwordBlocklistResource = "classpath:password-blocklist.txt";
    private String mfaEncryptionKey = "";
    private boolean allowAdminSwagger = false;
    private String prometheusScrapeToken = "";
    private List<String> trustedProxies = new ArrayList<>();

    @Valid
    @NotNull
    private Revocation revocation = new Revocation();

    @Valid
    @NotNull
    private Cookie cookie = new Cookie();

    @Valid
    @NotNull
    private Jwt jwt = new Jwt();

    @Valid
    @NotNull
    private Mfa mfa = new Mfa();

    @Valid
    @NotNull
    private Cors cors = new Cors();

    @Valid
    @NotNull
    private Seed seed = new Seed();

    public boolean isStrictValidation() {
        return strictValidation;
    }

    public void setStrictValidation(boolean strictValidation) {
        this.strictValidation = strictValidation;
    }

    public boolean isAllowEmbeddedDb() {
        return allowEmbeddedDb;
    }

    public void setAllowEmbeddedDb(boolean allowEmbeddedDb) {
        this.allowEmbeddedDb = allowEmbeddedDb;
    }

    public Cookie getCookie() {
        return cookie;
    }

    public void setCookie(Cookie cookie) {
        this.cookie = cookie != null ? cookie : new Cookie();
    }

    public Jwt getJwt() {
        return jwt;
    }

    public void setJwt(Jwt jwt) {
        this.jwt = jwt != null ? jwt : new Jwt();
    }

    public Mfa getMfa() {
        return mfa;
    }

    public void setMfa(Mfa mfa) {
        this.mfa = mfa != null ? mfa : new Mfa();
    }

    public Cors getCors() {
        return cors;
    }

    public void setCors(Cors cors) {
        this.cors = cors != null ? cors : new Cors();
    }

    public Seed getSeed() {
        return seed;
    }

    public void setSeed(Seed seed) {
        this.seed = seed != null ? seed : new Seed();
    }

    public String getEffectiveMfaEncryptionKey() {
        if (mfa != null && mfa.getEncryptionKey() != null && !mfa.getEncryptionKey().isBlank()) {
            return mfa.getEncryptionKey();
        }
        return mfaEncryptionKey;
    }

    public List<String> getEffectiveAllowedOrigins() {
        if (cors != null && cors.getAllowedOrigins() != null && !cors.getAllowedOrigins().isEmpty()) {
            return cors.getAllowedOrigins().stream()
                    .filter(s -> s != null && !s.isBlank())
                    .map(String::trim)
                    .toList();
        }
        return List.of();
    }

    public static class Cookie {
        private Boolean secure;
        private String sameSite = "Strict";

        public Boolean getSecure() {
            return secure;
        }

        public void setSecure(Boolean secure) {
            this.secure = secure;
        }

        public String getSameSite() {
            return sameSite;
        }

        public void setSameSite(String sameSite) {
            this.sameSite = sameSite;
        }
    }

    public static class Jwt {
        private String secret = "";
        private Duration accessTokenTtl = Duration.ofMinutes(15);
        private Duration refreshTokenTtl = Duration.ofDays(7);

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }

        public Duration getAccessTokenTtl() {
            return accessTokenTtl;
        }

        public void setAccessTokenTtl(Duration accessTokenTtl) {
            this.accessTokenTtl = accessTokenTtl;
        }

        public Duration getRefreshTokenTtl() {
            return refreshTokenTtl;
        }

        public void setRefreshTokenTtl(Duration refreshTokenTtl) {
            this.refreshTokenTtl = refreshTokenTtl;
        }
    }

    public static class Mfa {
        private String encryptionKey = "";
        private boolean requireForPrivileged = false;

        public String getEncryptionKey() {
            return encryptionKey;
        }

        public void setEncryptionKey(String encryptionKey) {
            this.encryptionKey = encryptionKey;
        }

        public boolean isRequireForPrivileged() {
            return requireForPrivileged;
        }

        public void setRequireForPrivileged(boolean requireForPrivileged) {
            this.requireForPrivileged = requireForPrivileged;
        }
    }

    public static class Cors {
        private List<String> allowedOrigins = new ArrayList<>();

        public List<String> getAllowedOrigins() {
            return allowedOrigins;
        }

        public void setAllowedOrigins(List<String> allowedOrigins) {
            this.allowedOrigins = allowedOrigins != null ? new ArrayList<>(allowedOrigins) : new ArrayList<>();
        }
    }

    public static class Seed {
        private boolean loadDemoData = false;
        private boolean requirePasswordChange = false;
        private String adminEmail = "";
        private String adminPassword = "";
        private String operatorEmail = "";
        private String operatorPassword = "";

        public boolean isLoadDemoData() {
            return loadDemoData;
        }

        public void setLoadDemoData(boolean loadDemoData) {
            this.loadDemoData = loadDemoData;
        }

        public boolean isRequirePasswordChange() {
            return requirePasswordChange;
        }

        public void setRequirePasswordChange(boolean requirePasswordChange) {
            this.requirePasswordChange = requirePasswordChange;
        }

        public String getAdminEmail() {
            return adminEmail;
        }

        public void setAdminEmail(String adminEmail) {
            this.adminEmail = adminEmail;
        }

        public String getAdminPassword() {
            return adminPassword;
        }

        public void setAdminPassword(String adminPassword) {
            this.adminPassword = adminPassword;
        }

        public String getOperatorEmail() {
            return operatorEmail;
        }

        public void setOperatorEmail(String operatorEmail) {
            this.operatorEmail = operatorEmail;
        }

        public String getOperatorPassword() {
            return operatorPassword;
        }

        public void setOperatorPassword(String operatorPassword) {
            this.operatorPassword = operatorPassword;
        }
    }

    public int getPasswordMaxAgeDays() {
        return passwordMaxAgeDays;
    }

    public void setPasswordMaxAgeDays(int passwordMaxAgeDays) {
        this.passwordMaxAgeDays = passwordMaxAgeDays;
    }

    public int getCustomerPasswordMaxAgeDays() {
        return customerPasswordMaxAgeDays;
    }

    public void setCustomerPasswordMaxAgeDays(int customerPasswordMaxAgeDays) {
        this.customerPasswordMaxAgeDays = customerPasswordMaxAgeDays;
    }

    public String getPasswordBlocklistResource() {
        return passwordBlocklistResource;
    }

    public void setPasswordBlocklistResource(String passwordBlocklistResource) {
        this.passwordBlocklistResource = passwordBlocklistResource;
    }

    public String getMfaEncryptionKey() {
        return mfaEncryptionKey;
    }

    public void setMfaEncryptionKey(String mfaEncryptionKey) {
        this.mfaEncryptionKey = mfaEncryptionKey;
    }

    public boolean isAllowAdminSwagger() {
        return allowAdminSwagger;
    }

    public void setAllowAdminSwagger(boolean allowAdminSwagger) {
        this.allowAdminSwagger = allowAdminSwagger;
    }

    public String getPrometheusScrapeToken() {
        return prometheusScrapeToken;
    }

    public void setPrometheusScrapeToken(String prometheusScrapeToken) {
        this.prometheusScrapeToken = prometheusScrapeToken;
    }

    public List<String> getTrustedProxies() {
        return trustedProxies;
    }

    public void setTrustedProxies(List<String> trustedProxies) {
        this.trustedProxies = trustedProxies != null ? new ArrayList<>(trustedProxies) : new ArrayList<>();
    }

    public Revocation getRevocation() {
        return revocation;
    }

    public void setRevocation(Revocation revocation) {
        this.revocation = revocation != null ? revocation : new Revocation();
    }

    public static class Revocation {
        private boolean failClosed = true;

        public boolean isFailClosed() {
            return failClosed;
        }

        public void setFailClosed(boolean failClosed) {
            this.failClosed = failClosed;
        }
    }
}
