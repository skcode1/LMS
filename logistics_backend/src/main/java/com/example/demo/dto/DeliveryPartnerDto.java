package com.example.demo.dto;

public class DeliveryPartnerDto {

    private Long id;
    private Long version;
    private String partnerCode;
    private String name;
    private String contactEmail;
    private String contactPhone;
    private String serviceTier;
    private Boolean active;

    public DeliveryPartnerDto() {
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
    public String getPartnerCode() { return partnerCode; }
    public void setPartnerCode(String partnerCode) { this.partnerCode = partnerCode; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getContactEmail() { return contactEmail; }
    public void setContactEmail(String contactEmail) { this.contactEmail = contactEmail; }
    public String getContactPhone() { return contactPhone; }
    public void setContactPhone(String contactPhone) { this.contactPhone = contactPhone; }
    public String getServiceTier() { return serviceTier; }
    public void setServiceTier(String serviceTier) { this.serviceTier = serviceTier; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
}
