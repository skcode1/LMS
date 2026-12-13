package com.example.demo.dto;

import jakarta.validation.constraints.Size;

public class OrderCancelRequest {

    @Size(max = 500, message = "Cancellation reason must be <= 500 characters")
    private String reason;

    private Long version;

    public OrderCancelRequest() {
    }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
}
