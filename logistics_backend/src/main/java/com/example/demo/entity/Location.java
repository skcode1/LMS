package com.example.demo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "locations")
public class Location extends AuditableEntity {

    public enum HubType {
        WAREHOUSE, DISTRIBUTION_CENTER, PORT, TRANSIT_HUB
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id", nullable = false, length = 64)
    private String organizationId = "DEFAULT";

    @Column(name = "code", unique = true, length = 64)
    private String code;

    @Column(name = "name", length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "hub_type", nullable = false, length = 32)
    private HubType hubType = HubType.WAREHOUSE;

    @Column(nullable = false, unique = true, length = 100)
    private String city;

    @Column(nullable = false, length = 100)
    private String state;

    @Column(nullable = false)
    private Double latitude;

    @Column(nullable = false)
    private Double longitude;

    @Column(nullable = false, length = 50)
    private String country = "IN";

    public Location() {
    }

    public Location(String city, String state, Double latitude, Double longitude, String country) {
        this.city = city;
        this.state = state;
        this.latitude = latitude;
        this.longitude = longitude;
        this.country = country != null && !country.isBlank() ? country : "IN";
    }

    public Location(String code, String name, HubType hubType,
                    String city, String state, Double latitude, Double longitude, String country) {
        this(city, state, latitude, longitude, country);
        this.code = code;
        this.name = name;
        this.hubType = hubType != null ? hubType : HubType.WAREHOUSE;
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

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public HubType getHubType() {
        return hubType;
    }

    public void setHubType(HubType hubType) {
        this.hubType = hubType != null ? hubType : HubType.WAREHOUSE;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public Double getLatitude() {
        return latitude;
    }

    public void setLatitude(Double latitude) {
        this.latitude = latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public void setLongitude(Double longitude) {
        this.longitude = longitude;
    }

    public String getCountry() {
        return country;
    }

    public void setCountry(String country) {
        this.country = country;
    }
}
