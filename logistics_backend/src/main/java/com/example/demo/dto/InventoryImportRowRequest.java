package com.example.demo.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import java.math.BigDecimal;

public class InventoryImportRowRequest {

    private String sku;
    private String name;
    private String variant;
    private String brand;
    private String category;
    private String warehouseCode;

    @JsonAlias({"binLocation", "aisle"})
    private String location;

    @JsonAlias({"price"})
    private BigDecimal unitPrice;

    private String currency;

    @JsonAlias({"stock", "availableQuantity"})
    private Integer initialAvailableQty;

    private Integer reorderThreshold;

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getVariant() {
        return variant;
    }

    public void setVariant(String variant) {
        this.variant = variant;
    }

    public String getBrand() {
        return brand;
    }

    public void setBrand(String brand) {
        this.brand = brand;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getWarehouseCode() {
        return warehouseCode;
    }

    public void setWarehouseCode(String warehouseCode) {
        this.warehouseCode = warehouseCode;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public void setUnitPrice(BigDecimal unitPrice) {
        this.unitPrice = unitPrice;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public Integer getInitialAvailableQty() {
        return initialAvailableQty;
    }

    public void setInitialAvailableQty(Integer initialAvailableQty) {
        this.initialAvailableQty = initialAvailableQty;
    }

    public Integer getReorderThreshold() {
        return reorderThreshold;
    }

    public void setReorderThreshold(Integer reorderThreshold) {
        this.reorderThreshold = reorderThreshold;
    }
}
