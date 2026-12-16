package com.example.demo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.BatchSize;

@Entity
@BatchSize(size = 50)
@Table(name = "shipments")
public class Shipment extends AuditableEntity {

    public enum Status {
        PENDING, IN_TRANSIT, OUT_FOR_DELIVERY, DELAYED, RTO_REQUESTED, RTO_COMPLETED, DELIVERED, CANCELLED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id", nullable = false, length = 64)
    private String organizationId = "DEFAULT";

    @Column(name = "owner_user_id")
    private Long ownerUserId;

    @Column(name = "public_tracking_token", nullable = false, length = 36)
    private String publicTrackingToken;

    @Column(nullable = false, length = 50)
    private String shipmentCode;

    @Column(nullable = false, length = 100)
    private String origin;

    @Column(nullable = false, length = 100)
    private String destination;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private Status status = Status.PENDING;

    @Column(nullable = false)
    private Integer progress = 0;

    @Column(name = "source_lat")
    private Double sourceLat;

    @Column(name = "source_lng")
    private Double sourceLng;

    @Column(name = "dest_lat")
    private Double destLat;

    @Column(name = "dest_lng")
    private Double destLng;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "vehicle_id")
    private Vehicle vehicle;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id")
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "delivery_partner_id")
    private DeliveryPartner deliveryPartner;

    @Column(name = "rto_reason", length = 500)
    private String rtoReason;

    @Column(name = "rto_requested_at")
    private Instant rtoRequestedAt;

    @Column(name = "rto_completed_at")
    private Instant rtoCompletedAt;

    @Column(name = "pod_notes", length = 500)
    private String podNotes;

    @Column(name = "delivered_by_role", length = 30)
    private String deliveredByRole;

    public Shipment() {
    }

    public Shipment(String shipmentCode, String origin, String destination) {
        this.shipmentCode = shipmentCode;
        this.origin = origin;
        this.destination = destination;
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

    public Status getStatus() {
        return status;
    }

    public void setStatus(Status status) {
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

    public Vehicle getVehicle() {
        return vehicle;
    }

    public void setVehicle(Vehicle vehicle) {
        this.vehicle = vehicle;
    }

    public Order getOrder() {
        return order;
    }

    public void setOrder(Order order) {
        this.order = order;
    }

    public DeliveryPartner getDeliveryPartner() {
        return deliveryPartner;
    }

    public void setDeliveryPartner(DeliveryPartner deliveryPartner) {
        this.deliveryPartner = deliveryPartner;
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

    public String getPodNotes() {
        return podNotes;
    }

    public void setPodNotes(String podNotes) {
        this.podNotes = podNotes;
    }

    public String getDeliveredByRole() {
        return deliveredByRole;
    }

    public void setDeliveredByRole(String deliveredByRole) {
        this.deliveredByRole = deliveredByRole;
    }

    public Long getOwnerUserId() {
        return ownerUserId;
    }

    public void setOwnerUserId(Long ownerUserId) {
        this.ownerUserId = ownerUserId;
    }

    public String getPublicTrackingToken() {
        return publicTrackingToken;
    }

    public void setPublicTrackingToken(String publicTrackingToken) {
        this.publicTrackingToken = publicTrackingToken;
    }

    @PrePersist
    void ensurePublicTrackingToken() {
        if (this.publicTrackingToken == null || this.publicTrackingToken.isBlank()) {
            this.publicTrackingToken = UUID.randomUUID().toString();
        }
    }
}
