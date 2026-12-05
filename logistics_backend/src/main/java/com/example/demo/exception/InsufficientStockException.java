package com.example.demo.exception;

/**
 * Thrown when an inventory reservation or deduction cannot be satisfied by current
 * availableQuantity. Extends IllegalArgumentException for backwards-compatible
 * caller contracts while mapping specifically to HTTP 409 Conflict in REST handlers.
 */
public class InsufficientStockException extends IllegalArgumentException {

    private final String sku;
    private final int availableQuantity;
    private final int requestedQuantity;

    public InsufficientStockException(String sku, int availableQuantity, int requestedQuantity) {
        super("Insufficient available stock for SKU " + sku
                + ": available=" + availableQuantity + ", requested=" + requestedQuantity);
        this.sku = sku;
        this.availableQuantity = availableQuantity;
        this.requestedQuantity = requestedQuantity;
    }

    public String getSku() {
        return sku;
    }

    public int getAvailableQuantity() {
        return availableQuantity;
    }

    public int getRequestedQuantity() {
        return requestedQuantity;
    }
}
