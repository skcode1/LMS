package com.example.demo.routing;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.annotation.Validated;

/**
 * Strongly typed routing, OSRM client, and dynamic multi-factor speed modeling configuration.
 */
@Configuration
@ConfigurationProperties(prefix = "app.routing")
@Validated
public class AppRoutingProperties {

    @Valid
    @NotNull
    private Osrm osrm = new Osrm();

    @Valid
    @NotNull
    private Speed speed = new Speed();

    public Osrm getOsrm() {
        return osrm;
    }

    public void setOsrm(Osrm osrm) {
        this.osrm = osrm != null ? osrm : new Osrm();
    }

    public Speed getSpeed() {
        return speed;
    }

    public void setSpeed(Speed speed) {
        this.speed = speed != null ? speed : new Speed();
    }

    public static class Osrm {

        private String baseUrl = "";
        private Duration connectTimeout = Duration.ofSeconds(3);
        private Duration readTimeout = Duration.ofSeconds(5);
        private boolean fallbackEnabled = true;
        private double detourFactor = 1.3;
        private int retryMaxAttempts = 2;
        private Duration retryBackoff = Duration.ofMillis(250);

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public Duration getConnectTimeout() {
            return connectTimeout;
        }

        public void setConnectTimeout(Duration connectTimeout) {
            this.connectTimeout = connectTimeout != null ? connectTimeout : Duration.ofSeconds(3);
        }

        public Duration getReadTimeout() {
            return readTimeout;
        }

        public void setReadTimeout(Duration readTimeout) {
            this.readTimeout = readTimeout != null ? readTimeout : Duration.ofSeconds(5);
        }

        public boolean isFallbackEnabled() {
            return fallbackEnabled;
        }

        public void setFallbackEnabled(boolean fallbackEnabled) {
            this.fallbackEnabled = fallbackEnabled;
        }

        public double getDetourFactor() {
            return detourFactor;
        }

        public void setDetourFactor(double detourFactor) {
            this.detourFactor = detourFactor;
        }

        public int getRetryMaxAttempts() {
            return retryMaxAttempts;
        }

        public void setRetryMaxAttempts(int retryMaxAttempts) {
            this.retryMaxAttempts = retryMaxAttempts;
        }

        public Duration getRetryBackoff() {
            return retryBackoff;
        }

        public void setRetryBackoff(Duration retryBackoff) {
            this.retryBackoff = retryBackoff != null ? retryBackoff : Duration.ofMillis(250);
        }
    }

    public static class Speed {

        @Positive
        private Double defaultFallbackKmh = 55.0;

        @Positive
        private double minSpeedKmh = 5.0;

        @Positive
        private double maxSpeedKmh = 110.0;

        @DecimalMin("0.05")
        @DecimalMax("0.95")
        private double telemetryEwmaAlpha = 0.35;

        private Map<String, Double> profileByRoadClass = new LinkedHashMap<>(Map.of(
                "HIGHWAY", 78.0,
                "ARTERIAL", 56.0,
                "URBAN", 32.0,
                "RURAL", 48.0
        ));

        private Map<String, Double> vehicleClassMultipliers = new LinkedHashMap<>(Map.of(
                "HEAVY_TRUCK", 0.88,
                "MEDIUM_VAN", 1.0,
                "EXPRESS_COURIER", 1.12
        ));

        private Map<String, Double> congestionMultipliers = new LinkedHashMap<>(Map.of(
                "LOW", 1.0,
                "MODERATE", 0.82,
                "HIGH", 0.62,
                "SEVERE", 0.42
        ));

        private Map<String, Double> congestionVarianceByLevel = new LinkedHashMap<>(Map.of(
                "LOW", 0.14,
                "MODERATE", 0.22,
                "HIGH", 0.32,
                "SEVERE", 0.45
        ));

        public Double getDefaultFallbackKmh() {
            return defaultFallbackKmh;
        }

        public void setDefaultFallbackKmh(Double defaultFallbackKmh) {
            this.defaultFallbackKmh = defaultFallbackKmh;
        }

        public double getMinSpeedKmh() {
            return minSpeedKmh;
        }

        public void setMinSpeedKmh(double minSpeedKmh) {
            this.minSpeedKmh = minSpeedKmh;
        }

        public double getMaxSpeedKmh() {
            return maxSpeedKmh;
        }

        public void setMaxSpeedKmh(double maxSpeedKmh) {
            this.maxSpeedKmh = maxSpeedKmh;
        }

        public double getTelemetryEwmaAlpha() {
            return telemetryEwmaAlpha;
        }

        public void setTelemetryEwmaAlpha(double telemetryEwmaAlpha) {
            this.telemetryEwmaAlpha = telemetryEwmaAlpha;
        }

        public Map<String, Double> getProfileByRoadClass() {
            return profileByRoadClass;
        }

        public void setProfileByRoadClass(Map<String, Double> profileByRoadClass) {
            if (profileByRoadClass != null) {
                this.profileByRoadClass = profileByRoadClass;
            }
        }

        public Map<String, Double> getVehicleClassMultipliers() {
            return vehicleClassMultipliers;
        }

        public void setVehicleClassMultipliers(Map<String, Double> vehicleClassMultipliers) {
            if (vehicleClassMultipliers != null) {
                this.vehicleClassMultipliers = vehicleClassMultipliers;
            }
        }

        public Map<String, Double> getCongestionMultipliers() {
            return congestionMultipliers;
        }

        public void setCongestionMultipliers(Map<String, Double> congestionMultipliers) {
            if (congestionMultipliers != null) {
                this.congestionMultipliers = congestionMultipliers;
            }
        }

        public Map<String, Double> getCongestionVarianceByLevel() {
            return congestionVarianceByLevel;
        }

        public void setCongestionVarianceByLevel(Map<String, Double> congestionVarianceByLevel) {
            if (congestionVarianceByLevel != null) {
                this.congestionVarianceByLevel = congestionVarianceByLevel;
            }
        }
    }
}
