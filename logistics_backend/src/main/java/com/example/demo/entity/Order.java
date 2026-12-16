package com.example.demo.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.BatchSize;

@Entity
@BatchSize(size = 50)
@Table(name = "orders")
public class Order extends AuditableEntity {

    public enum Status {
        PENDING, CONFIRMED, IN_TRANSIT, OUT_FOR_DELIVERY, DELAYED, RTO_REQUESTED, RTO_COMPLETED, DELIVERED, CANCELLED
    }

    public enum ReservationState {
        NONE, RESERVED, COMMITTED, RELEASED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id", nullable = false, length = 64)
    private String organizationId = "DEFAULT";

    @Column(name = "owner_user_id")
    private Long ownerUserId;

    @Column(nullable = false, length = 50)
    private String orderReference;

    @Column(nullable = false, length = 200)
    private String customer;

    @Column(nullable = false, length = 200)
    private String location;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private Status status = Status.PENDING;

    @Column(nullable = false)
    private Instant dispatchDate;

    @Column(name = "inventory_item_id")
    private Long inventoryItemId;

    @Column(nullable = false)
    private Integer quantity = 0;

    @Column(name = "reservation_state", nullable = false, length = 24)
    @Enumerated(EnumType.STRING)
    private ReservationState reservationState = ReservationState.NONE;

    @Column(name = "item_sku", length = 64)
    private String itemSku;

    @Column(name = "item_name", length = 160)
    private String itemName;

    @Column(name = "origin_hub", length = 120)
    private String originHub;

    @Column(name = "destination_city", length = 120)
    private String destinationCity;

    @Column(name = "recipient_name", length = 160)
    private String recipientName;

    @Column(name = "recipient_phone", length = 30)
    private String recipientPhone;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    @Column(name = "cancelled_by_role", length = 30)
    private String cancelledByRole;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "shipment_id")
    private Long shipmentId;

    @Column(name = "rto_reason", length = 500)
    private String rtoReason;

    @Column(name = "rto_requested_at")
    private Instant rtoRequestedAt;

    @Column(name = "rto_completed_at")
    private Instant rtoCompletedAt;

    @BatchSize(size = 50)
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    public Order() {
    }

    public Order(String orderReference, String customer, String location, Instant dispatchDate) {
        this.orderReference = orderReference;
        this.customer = customer;
        this.location = location;
        this.dispatchDate = dispatchDate;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getOrganizationId() {
        return organizationId;
    }

    public void setOrganizationId(String organizationId) {
        this.organizationId = (organizationId == null || organizationId.isBlank())
                ? "DEFAULT"
                : organizationId.trim().toUpperCase(java.util.Locale.ROOT);
    }

    public Long getOwnerUserId() {
        return ownerUserId;
    }

    public void setOwnerUserId(Long ownerUserId) {
        this.ownerUserId = ownerUserId;
    }

    public String getOrderReference() {
        return orderReference;
    }

    public void setOrderReference(String orderReference) {
        this.orderReference = orderReference;
    }

    public String getCustomer() {
        return customer;
    }

    public void setCustomer(String customer) {
        this.customer = customer;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public Status getStatus() {
        return status;
    }

    public void setStatus(Status status) {
        this.status = status;
    }

    public Instant getDispatchDate() {
        return dispatchDate;
    }

    public void setDispatchDate(Instant dispatchDate) {
        this.dispatchDate = dispatchDate;
    }

    public Long getInventoryItemId() {
        return inventoryItemId;
    }

    public void setInventoryItemId(Long inventoryItemId) {
        this.inventoryItemId = inventoryItemId;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }

    public ReservationState getReservationState() {
        return reservationState;
    }

    public void setReservationState(ReservationState reservationState) {
        this.reservationState = reservationState;
    }

    public List<OrderItem> getItems() {
        return items;
    }

    public void setItems(List<OrderItem> items) {
        this.items = items != null ? items : new ArrayList<>();
    }

    public void addItem(OrderItem item) {
        if (item == null) {
            return;
        }
        item.setOrder(this);
        this.items.add(item);
    }

    public String getItemSku() {
        return itemSku;
    }

    public void setItemSku(String itemSku) {
        this.itemSku = itemSku;
    }

    public String getItemName() {
        return itemName;
    }

    public void setItemName(String itemName) {
        this.itemName = itemName;
    }

    public String getDestinationCity() {
        return destinationCity;
    }

    public void setDestinationCity(String destinationCity) {
        this.destinationCity = destinationCity;
    }

    public String getOriginHub() {
        return originHub;
    }

    public void setOriginHub(String originHub) {
        this.originHub = originHub;
    }

    public String getRecipientName() {
        return recipientName;
    }

    public void setRecipientName(String recipientName) {
        this.recipientName = recipientName;
    }

    public String getRecipientPhone() {
        return recipientPhone;
    }

    public void setRecipientPhone(String recipientPhone) {
        this.recipientPhone = recipientPhone;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public void setCancellationReason(String cancellationReason) {
        this.cancellationReason = cancellationReason;
    }

    public String getCancelledByRole() {
        return cancelledByRole;
    }

    public void setCancelledByRole(String cancelledByRole) {
        this.cancelledByRole = cancelledByRole;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public void setCancelledAt(Instant cancelledAt) {
        this.cancelledAt = cancelledAt;
    }

    public String getRtoReason() {
        return rtoReason;
    }

    public void setRtoReason(String rtoReason) {
        this.rtoReason = rtoReason;
    }

    public Instant getRtoRequestedAt() {
        return rtoRequestedAt;
    }

    public void setRtoRequestedAt(Instant rtoRequestedAt) {
        this.rtoRequestedAt = rtoRequestedAt;
    }

    public Instant getRtoCompletedAt() {
        return rtoCompletedAt;
    }

    public void setRtoCompletedAt(Instant rtoCompletedAt) {
        this.rtoCompletedAt = rtoCompletedAt;
    }

    public Long getShipmentId() {
        return shipmentId;
    }

    public void setShipmentId(Long shipmentId) {
        this.shipmentId = shipmentId;
    }
}
