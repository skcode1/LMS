package com.example.demo.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "app.security")
public class AppSecurityProperties {

    private int passwordMaxAgeDays = 90;
    private int customerPasswordMaxAgeDays = 90;
    private String passwordBlocklistResource = "classpath:password-blocklist.txt";
    private String mfaEncryptionKey = "";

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
}
