package com.example.demo.dto;

public class OrderRadialTelemetryResponse {

    private long totalOrders;
    private long deliveredCount;
    private double deliveredPct;
    private long inTransitCount;
    private double inTransitPct;
    private long pendingCount;
    private double pendingPct;
    private long rtoOrCancelledCount;
    private double rtoOrCancelledPct;
    private double fulfillmentCompletionRate;
    private long activeReserveUnits;

    public OrderRadialTelemetryResponse() {
    }

    public OrderRadialTelemetryResponse(
            long totalOrders,
            long deliveredCount,
            double deliveredPct,
            long inTransitCount,
            double inTransitPct,
            long pendingCount,
            double pendingPct,
            long rtoOrCancelledCount,
            double rtoOrCancelledPct,
            double fulfillmentCompletionRate,
            long activeReserveUnits) {
        this.totalOrders = totalOrders;
        this.deliveredCount = deliveredCount;
        this.deliveredPct = deliveredPct;
        this.inTransitCount = inTransitCount;
        this.inTransitPct = inTransitPct;
        this.pendingCount = pendingCount;
        this.pendingPct = pendingPct;
        this.rtoOrCancelledCount = rtoOrCancelledCount;
        this.rtoOrCancelledPct = rtoOrCancelledPct;
        this.fulfillmentCompletionRate = fulfillmentCompletionRate;
        this.activeReserveUnits = activeReserveUnits;
    }

    public long getTotalOrders() {
        return totalOrders;
    }

    public void setTotalOrders(long totalOrders) {
        this.totalOrders = totalOrders;
    }

    public long getDeliveredCount() {
        return deliveredCount;
    }

    public void setDeliveredCount(long deliveredCount) {
        this.deliveredCount = deliveredCount;
    }

    public double getDeliveredPct() {
        return deliveredPct;
    }

    public void setDeliveredPct(double deliveredPct) {
        this.deliveredPct = deliveredPct;
    }

    public long getInTransitCount() {
        return inTransitCount;
    }

    public void setInTransitCount(long inTransitCount) {
        this.inTransitCount = inTransitCount;
    }

    public double getInTransitPct() {
        return inTransitPct;
    }

    public void setInTransitPct(double inTransitPct) {
        this.inTransitPct = inTransitPct;
    }

    public long getPendingCount() {
        return pendingCount;
    }

    public void setPendingCount(long pendingCount) {
        this.pendingCount = pendingCount;
    }

    public double getPendingPct() {
        return pendingPct;
    }

    public void setPendingPct(double pendingPct) {
        this.pendingPct = pendingPct;
    }

    public long getRtoOrCancelledCount() {
        return rtoOrCancelledCount;
    }

    public void setRtoOrCancelledCount(long rtoOrCancelledCount) {
        this.rtoOrCancelledCount = rtoOrCancelledCount;
    }

    public double getRtoOrCancelledPct() {
        return rtoOrCancelledPct;
    }

    public void setRtoOrCancelledPct(double rtoOrCancelledPct) {
        this.rtoOrCancelledPct = rtoOrCancelledPct;
    }

    public double getFulfillmentCompletionRate() {
        return fulfillmentCompletionRate;
    }

    public void setFulfillmentCompletionRate(double fulfillmentCompletionRate) {
        this.fulfillmentCompletionRate = fulfillmentCompletionRate;
    }

    public long getActiveReserveUnits() {
        return activeReserveUnits;
    }

    public void setActiveReserveUnits(long activeReserveUnits) {
        this.activeReserveUnits = activeReserveUnits;
    }
}
