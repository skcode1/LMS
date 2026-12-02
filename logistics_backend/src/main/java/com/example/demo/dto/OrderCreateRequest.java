package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;
import java.time.Instant;

public class OrderCreateRequest {

    @NotBlank
    private String orderReference;

    @NotBlank
    private String customer;

    @NotBlank
    private String location;

    private Instant dispatchDate;

    public OrderCreateRequest() {
    }

    public String getOrderReference() { return orderReference; }
    public void setOrderReference(String orderReference) { this.orderReference = orderReference; }
    public String getCustomer() { return customer; }
    public void setCustomer(String customer) { this.customer = customer; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public Instant getDispatchDate() { return dispatchDate; }
    public void setDispatchDate(Instant dispatchDate) { this.dispatchDate = dispatchDate; }
}
