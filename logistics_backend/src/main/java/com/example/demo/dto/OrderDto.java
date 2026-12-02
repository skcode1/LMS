package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;
import java.time.Instant;

public class OrderDto {

    private Long id;

    @NotBlank
    private String orderReference;

    @NotBlank
    private String customer;

    @NotBlank
    private String location;

    private String status;

    private Instant dispatchDate;

    public OrderDto() {
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getOrderReference() { return orderReference; }
    public void setOrderReference(String orderReference) { this.orderReference = orderReference; }
    public String getCustomer() { return customer; }
    public void setCustomer(String customer) { this.customer = customer; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getDispatchDate() { return dispatchDate; }
    public void setDispatchDate(Instant dispatchDate) { this.dispatchDate = dispatchDate; }
}
