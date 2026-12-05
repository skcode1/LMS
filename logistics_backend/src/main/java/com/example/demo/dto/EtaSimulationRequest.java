package com.example.demo.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

public class EtaSimulationRequest {

    @Positive
    private Long shipmentId;

    @Positive
    private Double distanceKm;

    @Positive
    private Double averageSpeedKmh;

    @PositiveOrZero
    private Double variabilityCoefficient;

    @Min(1)
    private Integer simulations;

    private Long seed;
    private String roadClass;
    private String vehicleClass;
    private String congestionLevel;

    public EtaSimulationRequest() {
    }

    public Long getShipmentId() { return shipmentId; }
    public void setShipmentId(Long shipmentId) { this.shipmentId = shipmentId; }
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
    public String getRoadClass() { return roadClass; }
    public void setRoadClass(String roadClass) { this.roadClass = roadClass; }
    public String getVehicleClass() { return vehicleClass; }
    public void setVehicleClass(String vehicleClass) { this.vehicleClass = vehicleClass; }
    public String getCongestionLevel() { return congestionLevel; }
    public void setCongestionLevel(String congestionLevel) { this.congestionLevel = congestionLevel; }
}
