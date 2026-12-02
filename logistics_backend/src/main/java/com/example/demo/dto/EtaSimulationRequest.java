package com.example.demo.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

public class EtaSimulationRequest {

    @NotNull
    @Positive
    private Double distanceKm;

    @NotNull
    @Positive
    private Double averageSpeedKmh;

    @PositiveOrZero
    private Double variabilityCoefficient = 0.2;

    @Positive
    private Integer simulations = 10000;

    private Long seed;

    public EtaSimulationRequest() {
    }

    public Double getDistanceKm() { return distanceKm; }
    public void setDistanceKm(Double distanceKm) { this.distanceKm = distanceKm; }
    public Double getAverageSpeedKmh() { return averageSpeedKmh; }
    public void setAverageSpeedKmh(Double averageSpeedKmh) { this.averageSpeedKmh = averageSpeedKmh; }
    public Double getVariabilityCoefficient() { return variabilityCoefficient; }
    public void setVariabilityCoefficient(Double variabilityCoefficient) { this.variabilityCoefficient = variabilityCoefficient; }
    public Integer getSimulations() { return simulations; }
    public void setSimulations(Integer simulations) { this.simulations = simulations; }
    public Long getSeed() { return seed; }
    public void setSeed(Long seed) { this.seed = seed; }
}
