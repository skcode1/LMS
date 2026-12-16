package com.example.demo.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class ShipmentCreateRequest {

    @NotBlank
    @Size(max = 50)
    private String shipmentCode;

    @NotBlank
    @Size(max = 100)
    private String origin;

    @NotBlank
    @Size(max = 100)
    private String destination;

    @Size(max = 50)
    private String vehicleCode;

    private Long orderId;

    private Long deliveryPartnerId;

    @Size(max = 64)
    private String deliveryPartnerCode;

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

    public ShipmentCreateRequest() {
    }

    public String getShipmentCode() { return shipmentCode; }
    public void setShipmentCode(String shipmentCode) { this.shipmentCode = shipmentCode; }
    public String getOrigin() { return origin; }
    public void setOrigin(String origin) { this.origin = origin; }
    public String getDestination() { return destination; }
    public void setDestination(String destination) { this.destination = destination; }
    public String getVehicleCode() { return vehicleCode; }
    public void setVehicleCode(String vehicleCode) { this.vehicleCode = vehicleCode; }
    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public Long getDeliveryPartnerId() { return deliveryPartnerId; }
    public void setDeliveryPartnerId(Long deliveryPartnerId) { this.deliveryPartnerId = deliveryPartnerId; }
    public String getDeliveryPartnerCode() { return deliveryPartnerCode; }
    public void setDeliveryPartnerCode(String deliveryPartnerCode) { this.deliveryPartnerCode = deliveryPartnerCode; }
    public Double getSourceLat() { return sourceLat; }
    public void setSourceLat(Double sourceLat) { this.sourceLat = sourceLat; }
    public Double getSourceLng() { return sourceLng; }
    public void setSourceLng(Double sourceLng) { this.sourceLng = sourceLng; }
    public Double getDestLat() { return destLat; }
    public void setDestLat(Double destLat) { this.destLat = destLat; }
    public Double getDestLng() { return destLng; }
    public void setDestLng(Double destLng) { this.destLng = destLng; }
}
