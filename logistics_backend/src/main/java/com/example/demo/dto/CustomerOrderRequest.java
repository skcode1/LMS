package com.example.demo.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public class CustomerOrderRequest {

    @Size(max = 50)
    private String orderReference;

    @Size(max = 200)
    private String customer;

    @Size(max = 200)
    private String location;

    @Size(max = 120)
    private String originHub;

    @Size(max = 120)
    private String destinationCity;

    @Size(max = 160)
    private String recipientName;

    @Size(max = 30)
    private String recipientPhone;

    @Size(max = 500)
    private String notes;

    private Instant dispatchDate;

    private Long inventoryItemId;

    @Size(max = 64)
    private String itemSku;

    @Size(max = 160)
    private String itemName;

    @Positive(message = "Quantity must be positive")
    private Integer quantity;

    @Valid
    private List<OrderItemRequest> items;

    public CustomerOrderRequest() {
    }

    public String getOrderReference() { return orderReference; }
    public void setOrderReference(String orderReference) { this.orderReference = orderReference; }
    public String getCustomer() { return customer; }
    public void setCustomer(String customer) { this.customer = customer; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public String getOriginHub() { return originHub; }
    public void setOriginHub(String originHub) { this.originHub = originHub; }
    public String getDestinationCity() { return destinationCity; }
    public void setDestinationCity(String destinationCity) { this.destinationCity = destinationCity; }
    public String getRecipientName() { return recipientName; }
    public void setRecipientName(String recipientName) { this.recipientName = recipientName; }
    public String getRecipientPhone() { return recipientPhone; }
    public void setRecipientPhone(String recipientPhone) { this.recipientPhone = recipientPhone; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public Instant getDispatchDate() { return dispatchDate; }
    public void setDispatchDate(Instant dispatchDate) { this.dispatchDate = dispatchDate; }
    public Long getInventoryItemId() { return inventoryItemId; }
    public void setInventoryItemId(Long inventoryItemId) { this.inventoryItemId = inventoryItemId; }
    public String getItemSku() { return itemSku; }
    public void setItemSku(String itemSku) { this.itemSku = itemSku; }
    public String getItemName() { return itemName; }
    public void setItemName(String itemName) { this.itemName = itemName; }
    public Integer getQuantity() { return quantity; }
    public void setQuantity(Integer quantity) { this.quantity = quantity; }
    public List<OrderItemRequest> getItems() { return items; }
    public void setItems(List<OrderItemRequest> items) { this.items = items; }
}
