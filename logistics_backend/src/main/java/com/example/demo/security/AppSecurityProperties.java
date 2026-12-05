package com.example.demo.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "app.security")
public class AppSecurityProperties {

    private boolean strictValidation = false;
    private boolean allowEmbeddedDb = false;
    private int passwordMaxAgeDays = 90;
    private int customerPasswordMaxAgeDays = 90;
    private String passwordBlocklistResource = "classpath:password-blocklist.txt";
    private String mfaEncryptionKey = "";
    private boolean allowAdminSwagger = false;
    private String prometheusScrapeToken = "";
    private Cookie cookie = new Cookie();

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
        this.cookie = cookie;
    }

    public static class Cookie {
        private Boolean secure;

        public Boolean getSecure() {
            return secure;
        }

        public void setSecure(Boolean secure) {
            this.secure = secure;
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
}
