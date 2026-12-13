package com.example.demo.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class DeliveryPartnerRequest {

    @NotBlank(message = "Partner code is required")
    @Pattern(regexp = "^[A-Za-z0-9_-]{3,64}$", message = "Partner code must be 3-64 alphanumeric, dash, or underscore characters")
    private String partnerCode;

    @NotBlank(message = "Partner name is required")
    @Size(max = 160, message = "Partner name must be <= 160 characters")
    private String name;

    @Email(message = "Contact email must be valid")
    @Size(max = 255)
    private String contactEmail;

    @Size(max = 30)
    private String contactPhone;

    @Pattern(regexp = "^(EXPRESS|STANDARD|FREIGHT)$", message = "Service tier must be EXPRESS, STANDARD, or FREIGHT")
    private String serviceTier = "STANDARD";

    private Boolean active = Boolean.TRUE;

    private Long version;

    public DeliveryPartnerRequest() {
    }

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
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
}
