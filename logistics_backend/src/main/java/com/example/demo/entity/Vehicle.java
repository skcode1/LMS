package com.example.demo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import org.hibernate.annotations.BatchSize;

@Entity
@BatchSize(size = 50)
@Table(name = "vehicles")
public class Vehicle extends AuditableEntity {

    public enum Status {
        AVAILABLE, IN_TRANSIT, ON_ROUTE, MAINTENANCE, OFFLINE
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id", nullable = false, length = 64)
    private String organizationId = "DEFAULT";

    @Column(nullable = false, length = 50)
    private String vehicleCode;

    @Column(name = "registration_number", length = 64)
    private String registrationNumber;

    @Column(nullable = false, length = 100)
    private String driverName;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private Status status = Status.AVAILABLE;

    @Column(length = 20)
    private String phone;

    @Column(name = "vehicle_class", nullable = false, length = 32)
    private String vehicleClass = "HEAVY_TRUCK";

    @Column(name = "capacity_kg", precision = 10, scale = 2)
    private BigDecimal capacityKg;

    @Column(name = "home_hub_code", length = 64)
    private String homeHubCode;

    public Vehicle() {
    }

    public Vehicle(String vehicleCode, String driverName, String phone) {
        this.vehicleCode = vehicleCode;
        this.driverName = driverName;
        this.phone = phone;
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

    public String getVehicleCode() {
        return vehicleCode;
    }

    public void setVehicleCode(String vehicleCode) {
        this.vehicleCode = vehicleCode;
    }

    public String getDriverName() {
        return driverName;
    }

    public void setDriverName(String driverName) {
        this.driverName = driverName;
    }

    public Status getStatus() {
        return status;
    }

    public void setStatus(Status status) {
        this.status = status;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getVehicleClass() {
        return vehicleClass;
    }

    public void setVehicleClass(String vehicleClass) {
        this.vehicleClass = vehicleClass != null && !vehicleClass.isBlank() ? vehicleClass : "HEAVY_TRUCK";
    }

    public String getRegistrationNumber() {
        return registrationNumber;
    }

    public void setRegistrationNumber(String registrationNumber) {
        this.registrationNumber = registrationNumber;
    }

    public BigDecimal getCapacityKg() {
        return capacityKg;
    }

    public void setCapacityKg(BigDecimal capacityKg) {
        this.capacityKg = capacityKg;
    }

    public String getHomeHubCode() {
        return homeHubCode;
    }

    public void setHomeHubCode(String homeHubCode) {
        this.homeHubCode = homeHubCode;
    }
}
