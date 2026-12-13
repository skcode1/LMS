package com.example.demo.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;

public class InventoryItemUpdateRequest {

    private String sku;
    private String name;

    @Min(0)
    private Integer stock;

    @DecimalMin("0")
    private BigDecimal price;

    private String warehouse;
    private String location;
    private Long version;

    public InventoryItemUpdateRequest() {
    }

    public String getSku() { return sku; }
    public void setSku(String sku) { this.sku = sku; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Integer getStock() { return stock; }
    public void setStock(Integer stock) { this.stock = stock; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public String getWarehouse() { return warehouse; }
    public void setWarehouse(String warehouse) { this.warehouse = warehouse; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
}
