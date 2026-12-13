package com.example.demo.dto;

public class LocationDto {

    private Long id;
    private String code;
    private String name;
    private String hubType;
    private String city;
    private String state;
    private Double latitude;
    private Double longitude;
    private String country;
    private Long version;

    public LocationDto() {
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getHubType() { return hubType; }
    public void setHubType(String hubType) { this.hubType = hubType; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getState() { return state; }
    public void setState(String state) { this.state = state; }
    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }
    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }
    public String getCountry() { return country; }
    public void setCountry(String country) { this.country = country; }
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
}
