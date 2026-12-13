package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;

public class CustomerShipmentStatusRequest {

    @NotBlank(message = "Status is required")
    private String status;

    private String reason;

    private Object itemConfirmation;

    private Long version;

    public CustomerShipmentStatusRequest() {
    }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public Object getItemConfirmation() { return itemConfirmation; }
    public void setItemConfirmation(Object itemConfirmation) { this.itemConfirmation = itemConfirmation; }
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
}
