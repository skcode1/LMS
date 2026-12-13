package com.example.demo.dto;

public class OrderDispatchRequest {

    private String shipmentCode;
    private String origin;
    private String destination;
    private String vehicleCode;
    private Long deliveryPartnerId;
    private String deliveryPartnerCode;
    private Long version;

    public OrderDispatchRequest() {
    }

    public String getShipmentCode() { return shipmentCode; }
    public void setShipmentCode(String shipmentCode) { this.shipmentCode = shipmentCode; }
    public String getOrigin() { return origin; }
    public void setOrigin(String origin) { this.origin = origin; }
    public String getDestination() { return destination; }
    public void setDestination(String destination) { this.destination = destination; }
    public String getVehicleCode() { return vehicleCode; }
    public void setVehicleCode(String vehicleCode) { this.vehicleCode = vehicleCode; }
    public Long getDeliveryPartnerId() { return deliveryPartnerId; }
    public void setDeliveryPartnerId(Long deliveryPartnerId) { this.deliveryPartnerId = deliveryPartnerId; }
    public String getDeliveryPartnerCode() { return deliveryPartnerCode; }
    public void setDeliveryPartnerCode(String deliveryPartnerCode) { this.deliveryPartnerCode = deliveryPartnerCode; }
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
}
