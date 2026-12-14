package com.example.demo.dto;

import jakarta.validation.constraints.NotNull;

public class CustomerShipmentStatusRequest {

    @NotNull
    private String status;

    private String reason;

    private Long version;

    private String itemConfirmation;

    public CustomerShipmentStatusRequest() {
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public String getItemConfirmation() {
        return itemConfirmation;
    }

    public void setItemConfirmation(String itemConfirmation) {
        this.itemConfirmation = itemConfirmation;
    }
}
