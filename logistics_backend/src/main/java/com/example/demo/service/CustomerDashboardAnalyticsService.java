package com.example.demo.service;

import com.example.demo.dto.CustomerDashboardAnalyticsResponse;
import com.example.demo.dto.CustomerDashboardAnalyticsResponse.CorridorBreakdownItem;
import com.example.demo.dto.CustomerDashboardAnalyticsResponse.DeliverySpeedTiers;
import com.example.demo.dto.CustomerDashboardAnalyticsResponse.KpiSummary;
import com.example.demo.dto.CustomerDashboardAnalyticsResponse.MonthlyActivityPoint;
import com.example.demo.dto.CustomerDashboardAnalyticsResponse.StatusBreakdown;
import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.Order;
import com.example.demo.entity.OrderItem;
import com.example.demo.entity.Shipment;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.security.CustomUserDetails;
import com.example.demo.security.TenantContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerDashboardAnalyticsService {

    private enum EffectiveBucket {
        DELIVERED,
        IN_PROGRESS,
        CANCELLED_OR_RTO
    }

    private final OrderRepository orderRepository;
    private final ShipmentRepository shipmentRepository;
    private final InventoryItemRepository inventoryItemRepository;

    public CustomerDashboardAnalyticsService(
            OrderRepository orderRepository,
            ShipmentRepository shipmentRepository,
            InventoryItemRepository inventoryItemRepository) {
        this.orderRepository = orderRepository;
        this.shipmentRepository = shipmentRepository;
        this.inventoryItemRepository = inventoryItemRepository;
    }

    @Transactional(readOnly = true)
    public CustomerDashboardAnalyticsResponse getAnalytics(String rawRange) {
        CustomUserDetails currentUser = TenantContext.resolveCurrentUser();
        if (currentUser == null || currentUser.getId() == null) {
            throw new AccessDeniedException("Authenticated user required");
        }
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Long ownerUserId = currentUser.getId();
        String range = normalizeRange(rawRange);

        List<Order> allOrders = orderRepository.findAllByOrganizationIdAndOwnerUserIdWithItems(orgId, ownerUserId);
        List<Shipment> allShipments = shipmentRepository.findAllByOrganizationIdAndOwnerUserIdWithOrder(orgId, ownerUserId);
        List<InventoryItem> orgInventory = inventoryItemRepository.findByOrganizationId(orgId);

        Map<Long, Shipment> shipmentByOrderId = new HashMap<>();
        for (Shipment shipment : allShipments) {
            if (shipment.getOrder() != null && shipment.getOrder().getId() != null) {
                shipmentByOrderId.putIfAbsent(shipment.getOrder().getId(), shipment);
            }
        }

        Map<Long, InventoryItem> inventoryById = new HashMap<>();
        Map<String, InventoryItem> inventoryBySku = new HashMap<>();
        for (InventoryItem item : orgInventory) {
            if (item.getId() != null) {
                inventoryById.put(item.getId(), item);
            }
            if (item.getSku() != null && !item.getSku().isBlank()) {
                inventoryBySku.putIfAbsent(item.getSku().trim().toUpperCase(Locale.ROOT), item);
            }
        }

        Instant now = Instant.now();
        Instant rangeCutoff = resolveCutoff(range, now);
        List<Order> scopedOrders = new ArrayList<>();
        for (Order order : allOrders) {
            Instant ts = resolveOrderTimestamp(order);
            if (rangeCutoff == null || (ts != null && !ts.isBefore(rangeCutoff))) {
                scopedOrders.add(order);
            }
        }

        long deliveredCount = 0;
        long inProgressCount = 0;
        long cancelledOrRtoCount = 0;
        BigDecimal totalSpendInr = BigDecimal.ZERO;

        long sameDayCount = 0;
        long nextDayCount = 0;
        long twoPlusDaysCount = 0;
        double totalDeliveryDays = 0.0;
        long deliveredWithDurationCount = 0;

        Map<String, HubAccumulator> hubAgg = new LinkedHashMap<>();

        for (Order order : scopedOrders) {
            Shipment linked = shipmentByOrderId.get(order.getId());
            EffectiveBucket bucket = classify(order, linked);

            if (bucket == EffectiveBucket.DELIVERED) {
                deliveredCount++;
            } else if (bucket == EffectiveBucket.IN_PROGRESS) {
                inProgressCount++;
            } else {
                cancelledOrRtoCount++;
            }

            boolean isCancelled = order.getStatus() == Order.Status.CANCELLED
                    || (linked != null && linked.getStatus() == Shipment.Status.CANCELLED);
            if (!isCancelled) {
                totalSpendInr = totalSpendInr.add(computeOrderSpend(order, inventoryById, inventoryBySku));
            }

            if (bucket == EffectiveBucket.DELIVERED) {
                Instant start = resolveOrderTimestamp(order);
                Instant end = linked != null && linked.getUpdatedAt() != null
                        ? linked.getUpdatedAt()
                        : order.getUpdatedAt();
                if (start != null && end != null) {
                    long elapsedMs = Math.max(0L, Duration.between(start, end).toMillis());
                    double hours = elapsedMs / 3_600_000.0;
                    double days = elapsedMs / 86_400_000.0;
                    totalDeliveryDays += days;
                    deliveredWithDurationCount++;
                    if (hours <= 24.0) {
                        sameDayCount++;
                    } else if (hours <= 48.0) {
                        nextDayCount++;
                    } else {
                        twoPlusDaysCount++;
                    }
                }
            }

            String hubName = resolveHubName(order, linked);
            HubAccumulator acc = hubAgg.computeIfAbsent(hubName, k -> new HubAccumulator(hubName));
            acc.orderCount++;
            if (bucket == EffectiveBucket.IN_PROGRESS) {
                acc.activeCount++;
            }
        }

        long totalOrders = scopedOrders.size();
        long resolvedCount = deliveredCount + cancelledOrRtoCount;
        Double fulfillmentRatePct = resolvedCount == 0
                ? null
                : round1((deliveredCount * 100.0) / resolvedCount);
        Double avgDeliveryDays = deliveredWithDurationCount == 0
                ? null
                : round2(totalDeliveryDays / deliveredWithDurationCount);

        // Trailing 30-day delta vs prior 30-day window (null when prior window has 0 orders/spend)
        Instant current30Start = now.minus(30, ChronoUnit.DAYS);
        Instant prior30Start = now.minus(60, ChronoUnit.DAYS);
        long current30Orders = 0;
        long prior30Orders = 0;
        BigDecimal current30Spend = BigDecimal.ZERO;
        BigDecimal prior30Spend = BigDecimal.ZERO;

        for (Order order : allOrders) {
            Instant ts = resolveOrderTimestamp(order);
            if (ts == null) {
                continue;
            }
            Shipment linked = shipmentByOrderId.get(order.getId());
            boolean isCancelled = order.getStatus() == Order.Status.CANCELLED
                    || (linked != null && linked.getStatus() == Shipment.Status.CANCELLED);
            BigDecimal orderSpend = isCancelled
                    ? BigDecimal.ZERO
                    : computeOrderSpend(order, inventoryById, inventoryBySku);

            if (!ts.isBefore(current30Start)) {
                current30Orders++;
                current30Spend = current30Spend.add(orderSpend);
            } else if (!ts.isBefore(prior30Start)) {
                prior30Orders++;
                prior30Spend = prior30Spend.add(orderSpend);
            }
        }

        Double ordersDeltaPercent = prior30Orders == 0
                ? null
                : round1(((current30Orders - prior30Orders) * 100.0) / prior30Orders);
        Double spendDeltaPercent = prior30Spend.compareTo(BigDecimal.ZERO) == 0
                ? null
                : round1(current30Spend.subtract(prior30Spend)
                        .multiply(BigDecimal.valueOf(100))
                        .divide(prior30Spend, 4, RoundingMode.HALF_UP)
                        .doubleValue());

        KpiSummary kpis = new KpiSummary(
                totalOrders,
                ordersDeltaPercent,
                totalSpendInr.setScale(2, RoundingMode.HALF_UP),
                spendDeltaPercent,
                fulfillmentRatePct,
                inProgressCount,
                avgDeliveryDays);

        StatusBreakdown statusBreakdown = new StatusBreakdown(
                totalOrders,
                deliveredCount,
                totalOrders == 0 ? 0.0 : round1((deliveredCount * 100.0) / totalOrders),
                inProgressCount,
                totalOrders == 0 ? 0.0 : round1((inProgressCount * 100.0) / totalOrders),
                cancelledOrRtoCount,
                totalOrders == 0 ? 0.0 : round1((cancelledOrRtoCount * 100.0) / totalOrders));

        List<MonthlyActivityPoint> monthlyActivity = buildMonthlyActivity(allOrders, shipmentByOrderId, now);
        DeliverySpeedTiers deliverySpeedTiers = new DeliverySpeedTiers(sameDayCount, nextDayCount, twoPlusDaysCount);

        List<CorridorBreakdownItem> corridorBreakdown = new ArrayList<>();
        for (HubAccumulator acc : hubAgg.values()) {
            long stockUnits = computeAvailableStockForHub(acc.hubName, orgInventory);
            corridorBreakdown.add(new CorridorBreakdownItem(
                    acc.hubName,
                    acc.orderCount,
                    acc.activeCount,
                    stockUnits));
        }
        corridorBreakdown.sort(Comparator
                .comparingLong(CorridorBreakdownItem::getOrderCount).reversed()
                .thenComparing(CorridorBreakdownItem::getHubName, String.CASE_INSENSITIVE_ORDER));

        return new CustomerDashboardAnalyticsResponse(
                range,
                kpis,
                statusBreakdown,
                monthlyActivity,
                deliverySpeedTiers,
                corridorBreakdown);
    }

    private List<MonthlyActivityPoint> buildMonthlyActivity(
            List<Order> allOrders,
            Map<Long, Shipment> shipmentByOrderId,
            Instant now) {
        YearMonth currentYm = YearMonth.from(now.atZone(ZoneOffset.UTC));
        Map<YearMonth, MonthAccumulator> buckets = new LinkedHashMap<>();
        for (int i = 5; i >= 0; i--) {
            YearMonth ym = currentYm.minusMonths(i);
            buckets.put(ym, new MonthAccumulator());
        }

        for (Order order : allOrders) {
            Instant ts = resolveOrderTimestamp(order);
            if (ts == null) {
                continue;
            }
            YearMonth ym = YearMonth.from(ts.atZone(ZoneOffset.UTC));
            MonthAccumulator acc = buckets.get(ym);
            if (acc == null) {
                continue;
            }
            acc.orderCount++;
            EffectiveBucket bucket = classify(order, shipmentByOrderId.get(order.getId()));
            if (bucket == EffectiveBucket.DELIVERED) {
                acc.deliveredCount++;
                acc.resolvedCount++;
            } else if (bucket == EffectiveBucket.CANCELLED_OR_RTO) {
                acc.resolvedCount++;
            }
        }

        List<MonthlyActivityPoint> points = new ArrayList<>(6);
        for (Map.Entry<YearMonth, MonthAccumulator> entry : buckets.entrySet()) {
            YearMonth ym = entry.getKey();
            MonthAccumulator acc = entry.getValue();
            String label = ym.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
            double rate = acc.resolvedCount == 0
                    ? 0.0
                    : round1((acc.deliveredCount * 100.0) / acc.resolvedCount);
            points.add(new MonthlyActivityPoint(label, acc.orderCount, acc.deliveredCount, rate));
        }
        return points;
    }

    private EffectiveBucket classify(Order order, Shipment linked) {
        if (linked != null && linked.getStatus() != null) {
            return switch (linked.getStatus()) {
                case DELIVERED -> EffectiveBucket.DELIVERED;
                case CANCELLED, RTO_REQUESTED, RTO_COMPLETED -> EffectiveBucket.CANCELLED_OR_RTO;
                case PENDING, IN_TRANSIT, OUT_FOR_DELIVERY, DELAYED -> EffectiveBucket.IN_PROGRESS;
            };
        }
        if (order.getStatus() == null) {
            return EffectiveBucket.IN_PROGRESS;
        }
        return switch (order.getStatus()) {
            case DELIVERED -> EffectiveBucket.DELIVERED;
            case CANCELLED, RTO_REQUESTED, RTO_COMPLETED -> EffectiveBucket.CANCELLED_OR_RTO;
            case PENDING, CONFIRMED, IN_TRANSIT, OUT_FOR_DELIVERY, DELAYED -> EffectiveBucket.IN_PROGRESS;
        };
    }

    private BigDecimal computeOrderSpend(
            Order order,
            Map<Long, InventoryItem> inventoryById,
            Map<String, InventoryItem> inventoryBySku) {
        if (order.getItems() != null && !order.getItems().isEmpty()) {
            BigDecimal sum = BigDecimal.ZERO;
            for (OrderItem item : order.getItems()) {
                int qty = item.getQuantity() != null ? Math.max(0, item.getQuantity()) : 0;
                BigDecimal unit = item.getUnitPrice();
                if (unit == null && item.getInventoryItem() != null) {
                    unit = item.getInventoryItem().getPrice();
                }
                if (unit != null && qty > 0) {
                    sum = sum.add(unit.multiply(BigDecimal.valueOf(qty)));
                }
            }
            return sum;
        }
        int qty = order.getQuantity() != null ? Math.max(0, order.getQuantity()) : 0;
        if (qty == 0) {
            return BigDecimal.ZERO;
        }
        InventoryItem resolved = null;
        if (order.getInventoryItemId() != null) {
            resolved = inventoryById.get(order.getInventoryItemId());
        }
        if (resolved == null && order.getItemSku() != null && !order.getItemSku().isBlank()) {
            resolved = inventoryBySku.get(order.getItemSku().trim().toUpperCase(Locale.ROOT));
        }
        if (resolved != null && resolved.getPrice() != null) {
            return resolved.getPrice().multiply(BigDecimal.valueOf(qty));
        }
        return BigDecimal.ZERO;
    }

    private long computeAvailableStockForHub(String hubName, List<InventoryItem> orgInventory) {
        if (hubName == null || hubName.isBlank() || orgInventory.isEmpty()) {
            return 0L;
        }
        String normalizedHub = hubName.trim().toUpperCase(Locale.ROOT);
        long stockSum = 0L;
        for (InventoryItem item : orgInventory) {
            boolean matches = equalsNormalized(item.getWarehouseCode(), normalizedHub)
                    || equalsNormalized(item.getWarehouse(), normalizedHub)
                    || equalsNormalized(item.getLocation(), normalizedHub);
            if (matches && item.getAvailableQuantity() != null) {
                stockSum += Math.max(0, item.getAvailableQuantity());
            }
        }
        return stockSum;
    }

    private boolean equalsNormalized(String value, String targetUpper) {
        return value != null && value.trim().toUpperCase(Locale.ROOT).equals(targetUpper);
    }

    private String resolveHubName(Order order, Shipment linked) {
        if (order.getOriginHub() != null && !order.getOriginHub().isBlank()) {
            return order.getOriginHub().trim();
        }
        if (linked != null && linked.getOrigin() != null && !linked.getOrigin().isBlank()) {
            return linked.getOrigin().trim();
        }
        if (order.getDestinationCity() != null && !order.getDestinationCity().isBlank()) {
            return order.getDestinationCity().trim();
        }
        if (order.getLocation() != null && !order.getLocation().isBlank()) {
            return order.getLocation().trim();
        }
        return "Unspecified";
    }

    private Instant resolveOrderTimestamp(Order order) {
        if (order.getCreatedAt() != null) {
            return order.getCreatedAt();
        }
        return order.getDispatchDate();
    }

    private String normalizeRange(String rawRange) {
        if (rawRange == null) {
            return "6M";
        }
        String upper = rawRange.trim().toUpperCase(Locale.ROOT);
        if ("30D".equals(upper) || "6M".equals(upper) || "ALL".equals(upper)) {
            return upper;
        }
        return "6M";
    }

    private Instant resolveCutoff(String range, Instant now) {
        if ("30D".equals(range)) {
            return now.minus(30, ChronoUnit.DAYS);
        }
        if ("6M".equals(range)) {
            YearMonth startMonth = YearMonth.from(now.atZone(ZoneOffset.UTC)).minusMonths(5);
            return startMonth.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        }
        return null;
    }

    private double round1(double val) {
        return Math.round(val * 10.0) / 10.0;
    }

    private double round2(double val) {
        return Math.round(val * 100.0) / 100.0;
    }

    private static class HubAccumulator {
        final String hubName;
        long orderCount = 0L;
        long activeCount = 0L;

        HubAccumulator(String hubName) {
            this.hubName = hubName;
        }
    }

    private static class MonthAccumulator {
        long orderCount = 0L;
        long deliveredCount = 0L;
        long resolvedCount = 0L;
    }
}
