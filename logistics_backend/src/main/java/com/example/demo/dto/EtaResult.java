package com.example.demo.dto;

import java.time.Instant;
import java.util.List;

public class EtaResult {

    private Double distanceKm;
    private Double averageSpeedKmh;
    private Double baseTimeHours;
    private Double p50Hours;
    private Double p85Hours;
    private Double p95Hours;
    private Instant p50Eta;
    private Instant p85Eta;
    private Instant p95Eta;
    private Integer simulations;
    private Long seed;

    public EtaResult() {
    }

    public Double getDistanceKm() { return distanceKm; }
    public void setDistanceKm(Double distanceKm) { this.distanceKm = distanceKm; }
    public Double getAverageSpeedKmh() { return averageSpeedKmh; }
    public void setAverageSpeedKmh(Double averageSpeedKmh) { this.averageSpeedKmh = averageSpeedKmh; }
    public Double getBaseTimeHours() { return baseTimeHours; }
    public void setBaseTimeHours(Double baseTimeHours) { this.baseTimeHours = baseTimeHours; }
    public Double getP50Hours() { return p50Hours; }
    public void setP50Hours(Double p50Hours) { this.p50Hours = p50Hours; }
    public Double getP85Hours() { return p85Hours; }
    public void setP85Hours(Double p85Hours) { this.p85Hours = p85Hours; }
    public Double getP95Hours() { return p95Hours; }
    public void setP95Hours(Double p95Hours) { this.p95Hours = p95Hours; }
    public Instant getP50Eta() { return p50Eta; }
    public void setP50Eta(Instant p50Eta) { this.p50Eta = p50Eta; }
    public Instant getP85Eta() { return p85Eta; }
    public void setP85Eta(Instant p85Eta) { this.p85Eta = p85Eta; }
    public Instant getP95Eta() { return p95Eta; }
    public void setP95Eta(Instant p95Eta) { this.p95Eta = p95Eta; }
    public Integer getSimulations() { return simulations; }
    public void setSimulations(Integer simulations) { this.simulations = simulations; }
    public Long getSeed() { return seed; }
    public void setSeed(Long seed) { this.seed = seed; }
}
