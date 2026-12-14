package com.example.demo.dto;

import java.math.BigDecimal;
import java.util.List;

public class CustomerDashboardAnalyticsResponse {

    private String range;
    private KpiSummary kpis;
    private StatusBreakdown statusBreakdown;
    private List<MonthlyActivityPoint> monthlyActivity;
    private DeliverySpeedTiers deliverySpeedTiers;
    private List<CorridorBreakdownItem> corridorBreakdown;

    public CustomerDashboardAnalyticsResponse() {
    }

    public CustomerDashboardAnalyticsResponse(
            String range,
            KpiSummary kpis,
            StatusBreakdown statusBreakdown,
            List<MonthlyActivityPoint> monthlyActivity,
            DeliverySpeedTiers deliverySpeedTiers,
            List<CorridorBreakdownItem> corridorBreakdown) {
        this.range = range;
        this.kpis = kpis;
        this.statusBreakdown = statusBreakdown;
        this.monthlyActivity = monthlyActivity;
        this.deliverySpeedTiers = deliverySpeedTiers;
        this.corridorBreakdown = corridorBreakdown;
    }

    public String getRange() {
        return range;
    }

    public void setRange(String range) {
        this.range = range;
    }

    public KpiSummary getKpis() {
        return kpis;
    }

    public void setKpis(KpiSummary kpis) {
        this.kpis = kpis;
    }

    public StatusBreakdown getStatusBreakdown() {
        return statusBreakdown;
    }

    public void setStatusBreakdown(StatusBreakdown statusBreakdown) {
        this.statusBreakdown = statusBreakdown;
    }

    public List<MonthlyActivityPoint> getMonthlyActivity() {
        return monthlyActivity;
    }

    public void setMonthlyActivity(List<MonthlyActivityPoint> monthlyActivity) {
        this.monthlyActivity = monthlyActivity;
    }

    public DeliverySpeedTiers getDeliverySpeedTiers() {
        return deliverySpeedTiers;
    }

    public void setDeliverySpeedTiers(DeliverySpeedTiers deliverySpeedTiers) {
        this.deliverySpeedTiers = deliverySpeedTiers;
    }

    public List<CorridorBreakdownItem> getCorridorBreakdown() {
        return corridorBreakdown;
    }

    public void setCorridorBreakdown(List<CorridorBreakdownItem> corridorBreakdown) {
        this.corridorBreakdown = corridorBreakdown;
    }

    public static class KpiSummary {
        private long totalOrders;
        private Double ordersDeltaPercent;
        private BigDecimal totalSpendInr;
        private Double spendDeltaPercent;
        private Double fulfillmentRatePct;
        private long activeInTransitCount;
        private Double avgDeliveryDays;

        public KpiSummary() {
        }

        public KpiSummary(
                long totalOrders,
                Double ordersDeltaPercent,
                BigDecimal totalSpendInr,
                Double spendDeltaPercent,
                Double fulfillmentRatePct,
                long activeInTransitCount,
                Double avgDeliveryDays) {
            this.totalOrders = totalOrders;
            this.ordersDeltaPercent = ordersDeltaPercent;
            this.totalSpendInr = totalSpendInr;
            this.spendDeltaPercent = spendDeltaPercent;
            this.fulfillmentRatePct = fulfillmentRatePct;
            this.activeInTransitCount = activeInTransitCount;
            this.avgDeliveryDays = avgDeliveryDays;
        }

        public long getTotalOrders() {
            return totalOrders;
        }

        public void setTotalOrders(long totalOrders) {
            this.totalOrders = totalOrders;
        }

        public Double getOrdersDeltaPercent() {
            return ordersDeltaPercent;
        }

        public void setOrdersDeltaPercent(Double ordersDeltaPercent) {
            this.ordersDeltaPercent = ordersDeltaPercent;
        }

        public BigDecimal getTotalSpendInr() {
            return totalSpendInr;
        }

        public void setTotalSpendInr(BigDecimal totalSpendInr) {
            this.totalSpendInr = totalSpendInr;
        }

        public Double getSpendDeltaPercent() {
            return spendDeltaPercent;
        }

        public void setSpendDeltaPercent(Double spendDeltaPercent) {
            this.spendDeltaPercent = spendDeltaPercent;
        }

        public Double getFulfillmentRatePct() {
            return fulfillmentRatePct;
        }

        public void setFulfillmentRatePct(Double fulfillmentRatePct) {
            this.fulfillmentRatePct = fulfillmentRatePct;
        }

        public long getActiveInTransitCount() {
            return activeInTransitCount;
        }

        public void setActiveInTransitCount(long activeInTransitCount) {
            this.activeInTransitCount = activeInTransitCount;
        }

        public Double getAvgDeliveryDays() {
            return avgDeliveryDays;
        }

        public void setAvgDeliveryDays(Double avgDeliveryDays) {
            this.avgDeliveryDays = avgDeliveryDays;
        }
    }

    public static class StatusBreakdown {
        private long total;
        private long deliveredCount;
        private double deliveredPct;
        private long inProgressCount;
        private double inProgressPct;
        private long cancelledOrRtoCount;
        private double cancelledOrRtoPct;

        public StatusBreakdown() {
        }

        public StatusBreakdown(
                long total,
                long deliveredCount,
                double deliveredPct,
                long inProgressCount,
                double inProgressPct,
                long cancelledOrRtoCount,
                double cancelledOrRtoPct) {
            this.total = total;
            this.deliveredCount = deliveredCount;
            this.deliveredPct = deliveredPct;
            this.inProgressCount = inProgressCount;
            this.inProgressPct = inProgressPct;
            this.cancelledOrRtoCount = cancelledOrRtoCount;
            this.cancelledOrRtoPct = cancelledOrRtoPct;
        }

        public long getTotal() {
            return total;
        }

        public void setTotal(long total) {
            this.total = total;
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

        public long getInProgressCount() {
            return inProgressCount;
        }

        public void setInProgressCount(long inProgressCount) {
            this.inProgressCount = inProgressCount;
        }

        public double getInProgressPct() {
            return inProgressPct;
        }

        public void setInProgressPct(double inProgressPct) {
            this.inProgressPct = inProgressPct;
        }

        public long getCancelledOrRtoCount() {
            return cancelledOrRtoCount;
        }

        public void setCancelledOrRtoCount(long cancelledOrRtoCount) {
            this.cancelledOrRtoCount = cancelledOrRtoCount;
        }

        public double getCancelledOrRtoPct() {
            return cancelledOrRtoPct;
        }

        public void setCancelledOrRtoPct(double cancelledOrRtoPct) {
            this.cancelledOrRtoPct = cancelledOrRtoPct;
        }
    }

    public static class MonthlyActivityPoint {
        private String monthLabel;
        private long orderCount;
        private long deliveredCount;
        private double fulfillmentRatePct;

        public MonthlyActivityPoint() {
        }

        public MonthlyActivityPoint(
                String monthLabel,
                long orderCount,
                long deliveredCount,
                double fulfillmentRatePct) {
            this.monthLabel = monthLabel;
            this.orderCount = orderCount;
            this.deliveredCount = deliveredCount;
            this.fulfillmentRatePct = fulfillmentRatePct;
        }

        public String getMonthLabel() {
            return monthLabel;
        }

        public void setMonthLabel(String monthLabel) {
            this.monthLabel = monthLabel;
        }

        public long getOrderCount() {
            return orderCount;
        }

        public void setOrderCount(long orderCount) {
            this.orderCount = orderCount;
        }

        public long getDeliveredCount() {
            return deliveredCount;
        }

        public void setDeliveredCount(long deliveredCount) {
            this.deliveredCount = deliveredCount;
        }

        public double getFulfillmentRatePct() {
            return fulfillmentRatePct;
        }

        public void setFulfillmentRatePct(double fulfillmentRatePct) {
            this.fulfillmentRatePct = fulfillmentRatePct;
        }
    }

    public static class DeliverySpeedTiers {
        private long sameDayCount;
        private long nextDayCount;
        private long twoPlusDaysCount;

        public DeliverySpeedTiers() {
        }

        public DeliverySpeedTiers(long sameDayCount, long nextDayCount, long twoPlusDaysCount) {
            this.sameDayCount = sameDayCount;
            this.nextDayCount = nextDayCount;
            this.twoPlusDaysCount = twoPlusDaysCount;
        }

        public long getSameDayCount() {
            return sameDayCount;
        }

        public void setSameDayCount(long sameDayCount) {
            this.sameDayCount = sameDayCount;
        }

        public long getNextDayCount() {
            return nextDayCount;
        }

        public void setNextDayCount(long nextDayCount) {
            this.nextDayCount = nextDayCount;
        }

        public long getTwoPlusDaysCount() {
            return twoPlusDaysCount;
        }

        public void setTwoPlusDaysCount(long twoPlusDaysCount) {
            this.twoPlusDaysCount = twoPlusDaysCount;
        }
    }

    public static class CorridorBreakdownItem {
        private String hubName;
        private long orderCount;
        private long activeCount;
        private long availableStockUnits;

        public CorridorBreakdownItem() {
        }

        public CorridorBreakdownItem(
                String hubName,
                long orderCount,
                long activeCount,
                long availableStockUnits) {
            this.hubName = hubName;
            this.orderCount = orderCount;
            this.activeCount = activeCount;
            this.availableStockUnits = availableStockUnits;
        }

        public String getHubName() {
            return hubName;
        }

        public void setHubName(String hubName) {
            this.hubName = hubName;
        }

        public long getOrderCount() {
            return orderCount;
        }

        public void setOrderCount(long orderCount) {
            this.orderCount = orderCount;
        }

        public long getActiveCount() {
            return activeCount;
        }

        public void setActiveCount(long activeCount) {
            this.activeCount = activeCount;
        }

        public long getAvailableStockUnits() {
            return availableStockUnits;
        }

        public void setAvailableStockUnits(long availableStockUnits) {
            this.availableStockUnits = availableStockUnits;
        }
    }
}
