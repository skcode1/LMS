package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.Instant;

public class ShipmentDto {

    private Long id;

    private Long version;

    @NotBlank
    private String shipmentCode;

    @NotBlank
    private String origin;

    @NotBlank
    private String destination;

    private String status;

    @NotNull
    @Positive
    private Integer progress;

    private Double sourceLat;

    private Double sourceLng;

    private Double destLat;

    private Double destLng;

    private String vehicleCode;

    private String driverName;

    private Long orderId;

    private String orderReference;

    private String publicTrackingToken;

    private Long deliveryPartnerId;

    private String deliveryPartnerCode;

    private String deliveryPartnerName;

    private String rtoReason;

    private Instant rtoRequestedAt;

    private Instant rtoCompletedAt;

    private String podNotes;

    private String deliveredByRole;

    public ShipmentDto() {
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
    public String getShipmentCode() { return shipmentCode; }
    public void setShipmentCode(String shipmentCode) { this.shipmentCode = shipmentCode; }
    public String getOrigin() { return origin; }
    public void setOrigin(String origin) { this.origin = origin; }
    public String getDestination() { return destination; }
    public void setDestination(String destination) { this.destination = destination; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Integer getProgress() { return progress; }
    public void setProgress(Integer progress) { this.progress = progress; }
    public Double getSourceLat() { return sourceLat; }
    public void setSourceLat(Double sourceLat) { this.sourceLat = sourceLat; }
    public Double getSourceLng() { return sourceLng; }
    public void setSourceLng(Double sourceLng) { this.sourceLng = sourceLng; }
    public Double getDestLat() { return destLat; }
    public void setDestLat(Double destLat) { this.destLat = destLat; }
    public Double getDestLng() { return destLng; }
    public void setDestLng(Double destLng) { this.destLng = destLng; }
    public String getVehicleCode() { return vehicleCode; }
    public void setVehicleCode(String vehicleCode) { this.vehicleCode = vehicleCode; }
    public String getDriverName() { return driverName; }
    public void setDriverName(String driverName) { this.driverName = driverName; }
    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public String getOrderReference() { return orderReference; }
    public void setOrderReference(String orderReference) { this.orderReference = orderReference; }
    public String getPublicTrackingToken() { return publicTrackingToken; }
    public void setPublicTrackingToken(String publicTrackingToken) { this.publicTrackingToken = publicTrackingToken; }
    public Long getDeliveryPartnerId() { return deliveryPartnerId; }
    public void setDeliveryPartnerId(Long deliveryPartnerId) { this.deliveryPartnerId = deliveryPartnerId; }
    public String getDeliveryPartnerCode() { return deliveryPartnerCode; }
    public void setDeliveryPartnerCode(String deliveryPartnerCode) { this.deliveryPartnerCode = deliveryPartnerCode; }
    public String getDeliveryPartnerName() { return deliveryPartnerName; }
    public void setDeliveryPartnerName(String deliveryPartnerName) { this.deliveryPartnerName = deliveryPartnerName; }
    public String getRtoReason() { return rtoReason; }
    public void setRtoReason(String rtoReason) { this.rtoReason = rtoReason; }
    public Instant getRtoRequestedAt() { return rtoRequestedAt; }
    public void setRtoRequestedAt(Instant rtoRequestedAt) { this.rtoRequestedAt = rtoRequestedAt; }
    public Instant getRtoCompletedAt() { return rtoCompletedAt; }
    public void setRtoCompletedAt(Instant rtoCompletedAt) { this.rtoCompletedAt = rtoCompletedAt; }
    public String getPodNotes() { return podNotes; }
    public void setPodNotes(String podNotes) { this.podNotes = podNotes; }
    public String getDeliveredByRole() { return deliveredByRole; }
    public void setDeliveredByRole(String deliveredByRole) { this.deliveredByRole = deliveredByRole; }
}
