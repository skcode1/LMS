package com.example.demo.entity;

import com.example.demo.exception.InsufficientStockException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import org.hibernate.annotations.BatchSize;

@Entity
@BatchSize(size = 50)
@Table(name = "inventory_items")
public class InventoryItem extends AuditableEntity {

    public enum Category {
        ELECTRONICS, APPAREL, HOME_KITCHEN, BEAUTY, GROCERY, FURNITURE, SPORTS
    }

    public enum StockStatus {
        IN_STOCK, LOW_STOCK, OUT_OF_STOCK
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id", nullable = false, length = 64)
    private String organizationId = "DEFAULT";

    @Column(nullable = false, length = 50)
    private String sku;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(length = 200)
    private String variant;

    @Column(length = 100)
    private String brand;

    @Column(nullable = false, length = 50)
    @Enumerated(EnumType.STRING)
    private Category category;

    @Column(nullable = false)
    private Integer stock = 0;

    @Column(name = "available_quantity", nullable = false)
    private Integer availableQuantity = 0;

    @Column(name = "reserved_quantity", nullable = false)
    private Integer reservedQuantity = 0;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Column(nullable = false, length = 200)
    private String warehouse;

    @Column(name = "warehouse_code", nullable = false, length = 64)
    private String warehouseCode = "GLOBAL";

    @Column(nullable = false, length = 100)
    private String location;

    @Column(nullable = false, length = 3)
    private String currency = "INR";

    @Column(name = "reorder_threshold", nullable = false)
    private Integer reorderThreshold = 20;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StockStatus stockStatus = StockStatus.IN_STOCK;

    public InventoryItem() {
    }

    public InventoryItem(String sku, String name, Category category, Integer stock,
                         BigDecimal price, String warehouse, String location) {
        this.sku = sku;
        this.name = name;
        this.category = category;
        int initialStock = stock != null ? stock : 0;
        this.availableQuantity = initialStock;
        this.reservedQuantity = 0;
        this.stock = initialStock;
        this.price = price;
        this.warehouse = warehouse;
        this.location = location;
        this.stockStatus = computeStockStatus(initialStock);
    }

    private StockStatus computeStockStatus(Integer available) {
        if (available == null || available <= 0) {
            return StockStatus.OUT_OF_STOCK;
        }
        int threshold = this.reorderThreshold != null && this.reorderThreshold >= 0
                ? this.reorderThreshold
                : 20;
        if (available <= threshold) {
            return StockStatus.LOW_STOCK;
        }
        return StockStatus.IN_STOCK;
    }

    @PrePersist
    @PreUpdate
    protected void enforceStockInvariants() {
        int avail = this.availableQuantity != null ? this.availableQuantity : 0;
        int reserved = this.reservedQuantity != null ? this.reservedQuantity : 0;
        if (avail < 0 || reserved < 0) {
            throw new IllegalStateException("Inventory availableQuantity and reservedQuantity must be non-negative");
        }
        this.availableQuantity = avail;
        this.reservedQuantity = reserved;
        this.stock = avail + reserved;
        this.stockStatus = computeStockStatus(avail);
    }

    public void adjustAvailableStock(int newAvailableQuantity) {
        if (newAvailableQuantity < 0) {
            throw new IllegalArgumentException("Available stock cannot be negative");
        }
        this.availableQuantity = newAvailableQuantity;
        int reserved = this.reservedQuantity != null ? this.reservedQuantity : 0;
        this.stock = newAvailableQuantity + reserved;
        this.stockStatus = computeStockStatus(newAvailableQuantity);
    }

    public void reserve(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Reservation quantity must be positive");
        }
        int avail = this.availableQuantity != null ? this.availableQuantity : 0;
        if (avail < quantity) {
            throw new InsufficientStockException(this.sku, avail, quantity);
        }
        int reserved = this.reservedQuantity != null ? this.reservedQuantity : 0;
        this.availableQuantity = avail - quantity;
        this.reservedQuantity = reserved + quantity;
        this.stock = this.availableQuantity + this.reservedQuantity;
        this.stockStatus = computeStockStatus(this.availableQuantity);
    }

    public void commitReserved(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Commit quantity must be positive");
        }
        int reserved = this.reservedQuantity != null ? this.reservedQuantity : 0;
        if (reserved < quantity) {
            throw new IllegalStateException("Cannot commit " + quantity + " reserved units for SKU "
                    + this.sku + " when reservedQuantity=" + reserved);
        }
        int avail = this.availableQuantity != null ? this.availableQuantity : 0;
        this.reservedQuantity = reserved - quantity;
        this.stock = avail + this.reservedQuantity;
        this.stockStatus = computeStockStatus(avail);
    }

    public void releaseReserved(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Release quantity must be positive");
        }
        int reserved = this.reservedQuantity != null ? this.reservedQuantity : 0;
        if (reserved < quantity) {
            throw new IllegalStateException("Cannot release " + quantity + " reserved units for SKU "
                    + this.sku + " when reservedQuantity=" + reserved);
        }
        int avail = this.availableQuantity != null ? this.availableQuantity : 0;
        this.reservedQuantity = reserved - quantity;
        this.availableQuantity = avail + quantity;
        this.stock = this.availableQuantity + this.reservedQuantity;
        this.stockStatus = computeStockStatus(this.availableQuantity);
    }

    public void restoreCommitted(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Restore quantity must be positive");
        }
        int avail = this.availableQuantity != null ? this.availableQuantity : 0;
        int reserved = this.reservedQuantity != null ? this.reservedQuantity : 0;
        this.availableQuantity = avail + quantity;
        this.stock = this.availableQuantity + reserved;
        this.stockStatus = computeStockStatus(this.availableQuantity);
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getOrganizationId() {
        return organizationId;
    }

    public void setOrganizationId(String organizationId) {
        this.organizationId = (organizationId == null || organizationId.isBlank())
                ? "DEFAULT"
                : organizationId.trim().toUpperCase(java.util.Locale.ROOT);
    }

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

    public Category getCategory() {
        return category;
    }

    public void setCategory(Category category) {
        this.category = category;
    }

    public Integer getStock() {
        return stock;
    }

    public void setStock(Integer stock) {
        if (stock == null || stock < 0) {
            throw new IllegalArgumentException("Stock cannot be negative");
        }
        adjustAvailableStock(stock);
    }

    public Integer getAvailableQuantity() {
        return availableQuantity;
    }

    public void setAvailableQuantity(Integer availableQuantity) {
        this.availableQuantity = availableQuantity != null ? availableQuantity : 0;
        int reserved = this.reservedQuantity != null ? this.reservedQuantity : 0;
        this.stock = this.availableQuantity + reserved;
        this.stockStatus = computeStockStatus(this.availableQuantity);
    }

    public Integer getReservedQuantity() {
        return reservedQuantity;
    }

    public void setReservedQuantity(Integer reservedQuantity) {
        this.reservedQuantity = reservedQuantity != null ? reservedQuantity : 0;
        int avail = this.availableQuantity != null ? this.availableQuantity : 0;
        this.stock = avail + this.reservedQuantity;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public String getWarehouse() {
        return warehouse;
    }

    public void setWarehouse(String warehouse) {
        this.warehouse = warehouse;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public StockStatus getStockStatus() {
        return stockStatus;
    }

    public String getWarehouseCode() {
        return warehouseCode;
    }

    public void setWarehouseCode(String warehouseCode) {
        this.warehouseCode = warehouseCode != null && !warehouseCode.isBlank() ? warehouseCode.trim() : "GLOBAL";
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency != null && !currency.isBlank() ? currency.trim().toUpperCase() : "INR";
    }

    public Integer getReorderThreshold() {
        return reorderThreshold;
    }

    public void setReorderThreshold(Integer reorderThreshold) {
        this.reorderThreshold = reorderThreshold != null && reorderThreshold >= 0 ? reorderThreshold : 20;
        this.stockStatus = computeStockStatus(this.availableQuantity);
    }
}
