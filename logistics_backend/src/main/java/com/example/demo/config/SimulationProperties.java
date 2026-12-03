package com.example.demo.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Externalized configuration defaults and bounds for Monte Carlo ETA simulations.
 */
@Configuration
@ConfigurationProperties(prefix = "app.simulation")
public class SimulationProperties {

    private int defaultIterations = 3000;
    private int maxIterations = 50000;
    private double defaultSpeedKmh = 55.0;
    private double defaultVariabilityCoefficient = 0.2;
    private Long deterministicSeed;

    public int getDefaultIterations() {
        return defaultIterations;
    }

    public void setDefaultIterations(int defaultIterations) {
        this.defaultIterations = defaultIterations;
    }

    public int getMaxIterations() {
        return maxIterations;
    }

    public void setMaxIterations(int maxIterations) {
        this.maxIterations = maxIterations;
    }

    public double getDefaultSpeedKmh() {
        return defaultSpeedKmh;
    }

    public void setDefaultSpeedKmh(double defaultSpeedKmh) {
        this.defaultSpeedKmh = defaultSpeedKmh;
    }

    public double getDefaultVariabilityCoefficient() {
        return defaultVariabilityCoefficient;
    }

    public void setDefaultVariabilityCoefficient(double defaultVariabilityCoefficient) {
        this.defaultVariabilityCoefficient = defaultVariabilityCoefficient;
    }

    public Long getDeterministicSeed() {
        return deterministicSeed;
    }

    public void setDeterministicSeed(Long deterministicSeed) {
        this.deterministicSeed = deterministicSeed;
    }
}
