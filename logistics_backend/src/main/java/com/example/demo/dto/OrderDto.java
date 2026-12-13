package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.util.List;

public class OrderDto {

    private Long id;

    private Long version;

    @NotBlank
    private String orderReference;

    @NotBlank
    private String customer;

    @NotBlank
    private String location;

    private String status;

    private String reservationState;

    private Long inventoryItemId;

    private String itemSku;

    private String itemName;

    private String originHub;

    private String destinationCity;

    private String recipientName;

    private String recipientPhone;

    private String notes;

    private Integer quantity;

    private String cancellationReason;

    private String cancelledByRole;

    private Instant cancelledAt;

    private Long shipmentId;

    private String shipmentCode;

    private String publicTrackingToken;

    private String deliveryPartnerName;

    private String shipmentStatus;

    private Integer shipmentProgress;

    private List<OrderItemDto> items;

    private Instant dispatchDate;

    public OrderDto() {
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
    public String getOrderReference() { return orderReference; }
    public void setOrderReference(String orderReference) { this.orderReference = orderReference; }
    public String getCustomer() { return customer; }
    public void setCustomer(String customer) { this.customer = customer; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getReservationState() { return reservationState; }
    public void setReservationState(String reservationState) { this.reservationState = reservationState; }
    public Long getInventoryItemId() { return inventoryItemId; }
    public void setInventoryItemId(Long inventoryItemId) { this.inventoryItemId = inventoryItemId; }
    public String getItemSku() { return itemSku; }
    public void setItemSku(String itemSku) { this.itemSku = itemSku; }
    public String getItemName() { return itemName; }
    public void setItemName(String itemName) { this.itemName = itemName; }
    public String getDestinationCity() { return destinationCity; }
    public void setDestinationCity(String destinationCity) { this.destinationCity = destinationCity; }
    public String getOriginHub() { return originHub; }
    public void setOriginHub(String originHub) { this.originHub = originHub; }
    public String getRecipientName() { return recipientName; }
    public void setRecipientName(String recipientName) { this.recipientName = recipientName; }
    public String getRecipientPhone() { return recipientPhone; }
    public void setRecipientPhone(String recipientPhone) { this.recipientPhone = recipientPhone; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public Integer getQuantity() { return quantity; }
    public void setQuantity(Integer quantity) { this.quantity = quantity; }
    public String getCancellationReason() { return cancellationReason; }
    public void setCancellationReason(String cancellationReason) { this.cancellationReason = cancellationReason; }
    public String getCancelledByRole() { return cancelledByRole; }
    public void setCancelledByRole(String cancelledByRole) { this.cancelledByRole = cancelledByRole; }
    public Instant getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(Instant cancelledAt) { this.cancelledAt = cancelledAt; }
    public Long getShipmentId() { return shipmentId; }
    public void setShipmentId(Long shipmentId) { this.shipmentId = shipmentId; }
    public String getShipmentCode() { return shipmentCode; }
    public void setShipmentCode(String shipmentCode) { this.shipmentCode = shipmentCode; }
    public String getPublicTrackingToken() { return publicTrackingToken; }
    public void setPublicTrackingToken(String publicTrackingToken) { this.publicTrackingToken = publicTrackingToken; }
    public String getDeliveryPartnerName() { return deliveryPartnerName; }
    public void setDeliveryPartnerName(String deliveryPartnerName) { this.deliveryPartnerName = deliveryPartnerName; }
    public String getShipmentStatus() { return shipmentStatus; }
    public void setShipmentStatus(String shipmentStatus) { this.shipmentStatus = shipmentStatus; }
    public Integer getShipmentProgress() { return shipmentProgress; }
    public void setShipmentProgress(Integer shipmentProgress) { this.shipmentProgress = shipmentProgress; }
    public List<OrderItemDto> getItems() { return items; }
    public void setItems(List<OrderItemDto> items) { this.items = items; }
    public Instant getDispatchDate() { return dispatchDate; }
    public void setDispatchDate(Instant dispatchDate) { this.dispatchDate = dispatchDate; }
}
