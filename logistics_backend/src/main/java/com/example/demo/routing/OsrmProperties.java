package com.example.demo.routing;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "osrm")
public class OsrmProperties {

    private String baseUrl = "https://router.project-osrm.org";
    private int connectTimeoutMs = 3000;
    private int readTimeoutMs = 10000;
    private Fallback fallback = new Fallback();
    private Retry retry = new Retry();

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public int getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public void setConnectTimeoutMs(int connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public int getReadTimeoutMs() {
        return readTimeoutMs;
    }

    public void setReadTimeoutMs(int readTimeoutMs) {
        this.readTimeoutMs = readTimeoutMs;
    }

    public Fallback getFallback() {
        return fallback;
    }

    public void setFallback(Fallback fallback) {
        this.fallback = fallback != null ? fallback : new Fallback();
    }

    public Retry getRetry() {
        return retry;
    }

    public void setRetry(Retry retry) {
        this.retry = retry != null ? retry : new Retry();
    }

    public static class Fallback {

        private boolean enabled = true;
        private double detourFactor = 1.3;
        private double averageSpeedKmh = 50.0;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public double getDetourFactor() {
            return detourFactor;
        }

        public void setDetourFactor(double detourFactor) {
            this.detourFactor = detourFactor;
        }

        public double getAverageSpeedKmh() {
            return averageSpeedKmh;
        }

        public void setAverageSpeedKmh(double averageSpeedKmh) {
            this.averageSpeedKmh = averageSpeedKmh;
        }
    }

    public static class Retry {

        private int maxAttempts = 2;
        private long backoffMs = 250L;

        public int getMaxAttempts() {
            return maxAttempts;
        }

        public void setMaxAttempts(int maxAttempts) {
            this.maxAttempts = maxAttempts;
        }

        public long getBackoffMs() {
            return backoffMs;
        }

        public void setBackoffMs(long backoffMs) {
            this.backoffMs = backoffMs;
        }
    }
}
