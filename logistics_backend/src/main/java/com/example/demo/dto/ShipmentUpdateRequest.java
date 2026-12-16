package com.example.demo.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public class ShipmentUpdateRequest {

    @Size(max = 50)
    private String shipmentCode;
    @Size(max = 100)
    private String origin;
    @Size(max = 100)
    private String destination;
    @Size(max = 50)
    private String vehicleCode;
    private String status;

    @Min(0)
    @Max(100)
    private Integer progress;

    @DecimalMin("-90")
    @DecimalMax("90")
    private Double sourceLat;
    @DecimalMin("-180")
    @DecimalMax("180")
    private Double sourceLng;
    @DecimalMin("-90")
    @DecimalMax("90")
    private Double destLat;
    @DecimalMin("-180")
    @DecimalMax("180")
    private Double destLng;
    private Long orderId;
    private Long deliveryPartnerId;
    private String deliveryPartnerCode;
    private Long version;

    public ShipmentUpdateRequest() {
    }

    public String getShipmentCode() {
        return shipmentCode;
    }

    public void setShipmentCode(String shipmentCode) {
        this.shipmentCode = shipmentCode;
    }

    public String getOrigin() {
        return origin;
    }

    public void setOrigin(String origin) {
        this.origin = origin;
    }

    public String getDestination() {
        return destination;
    }

    public void setDestination(String destination) {
        this.destination = destination;
    }

    public String getVehicleCode() {
        return vehicleCode;
    }

    public void setVehicleCode(String vehicleCode) {
        this.vehicleCode = vehicleCode;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Integer getProgress() {
        return progress;
    }

    public void setProgress(Integer progress) {
        this.progress = progress;
    }

    public Double getSourceLat() {
        return sourceLat;
    }

    public void setSourceLat(Double sourceLat) {
        this.sourceLat = sourceLat;
    }

    public Double getSourceLng() {
        return sourceLng;
    }

    public void setSourceLng(Double sourceLng) {
        this.sourceLng = sourceLng;
    }

    public Double getDestLat() {
        return destLat;
    }

    public void setDestLat(Double destLat) {
        this.destLat = destLat;
    }

    public Double getDestLng() {
        return destLng;
    }

    public void setDestLng(Double destLng) {
        this.destLng = destLng;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public Long getDeliveryPartnerId() {
        return deliveryPartnerId;
    }

    public void setDeliveryPartnerId(Long deliveryPartnerId) {
        this.deliveryPartnerId = deliveryPartnerId;
    }

    public String getDeliveryPartnerCode() {
        return deliveryPartnerCode;
    }

    public void setDeliveryPartnerCode(String deliveryPartnerCode) {
        this.deliveryPartnerCode = deliveryPartnerCode;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }
}
