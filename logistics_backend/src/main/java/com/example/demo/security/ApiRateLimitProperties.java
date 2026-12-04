package com.example.demo.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "app.rate-limit")
public class ApiRateLimitProperties {

    private boolean enabled = true;
    private int authenticatedRequestsPerMinute = 120;
    private int anonymousRequestsPerMinute = 30;
    private int writeRequestsPerMinute = 40;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getAuthenticatedRequestsPerMinute() {
        return authenticatedRequestsPerMinute;
    }

    public void setAuthenticatedRequestsPerMinute(int authenticatedRequestsPerMinute) {
        this.authenticatedRequestsPerMinute = authenticatedRequestsPerMinute;
    }

    public int getAnonymousRequestsPerMinute() {
        return anonymousRequestsPerMinute;
    }

    public void setAnonymousRequestsPerMinute(int anonymousRequestsPerMinute) {
        this.anonymousRequestsPerMinute = anonymousRequestsPerMinute;
    }

    public int getWriteRequestsPerMinute() {
        return writeRequestsPerMinute;
    }

    public void setWriteRequestsPerMinute(int writeRequestsPerMinute) {
        this.writeRequestsPerMinute = writeRequestsPerMinute;
    }
}
