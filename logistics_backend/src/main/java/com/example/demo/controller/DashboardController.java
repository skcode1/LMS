package com.example.demo.controller;

import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.repository.TelemetryEventRepository;
import com.example.demo.entity.TelemetryEvent;
import com.example.demo.entity.TelemetryEvent.Type;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dashboard")
@Tag(name = "Dashboard", description = "Operations KPIs and live event stream")
public class DashboardController {

    private final ShipmentRepository shipmentRepository;
    private final OrderRepository orderRepository;
    private final InventoryItemRepository inventoryRepository;
    private final TelemetryEventRepository telemetryRepository;

    public DashboardController(ShipmentRepository shipmentRepository,
                               OrderRepository orderRepository,
                               InventoryItemRepository inventoryRepository,
                               TelemetryEventRepository telemetryRepository) {
        this.shipmentRepository = shipmentRepository;
        this.orderRepository = orderRepository;
        this.inventoryRepository = inventoryRepository;
        this.telemetryRepository = telemetryRepository;
    }

    @GetMapping("/kpis")
    @Operation(summary = "Get live KPI metrics")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Map<String, Object>> getKpis() {
        Map<String, Object> kpis = new HashMap<>();
        long activeShipments = shipmentRepository.countByStatusIn(List.of(
                com.example.demo.entity.Shipment.Status.PENDING,
                com.example.demo.entity.Shipment.Status.IN_TRANSIT));
        long deliveredShipments = shipmentRepository.countByStatus(com.example.demo.entity.Shipment.Status.DELIVERED);
        long totalOrders = orderRepository.count();
        long deliveredOrders = orderRepository.countByStatus(com.example.demo.entity.Order.Status.DELIVERED);
        long totalInventory = inventoryRepository.count();
        long lowStock = inventoryRepository.countByStockStatus(com.example.demo.entity.InventoryItem.StockStatus.LOW_STOCK);
        long outOfStock = inventoryRepository.countByStockStatus(com.example.demo.entity.InventoryItem.StockStatus.OUT_OF_STOCK);

        kpis.put("activeShipments", activeShipments);
        kpis.put("deliveredShipments", deliveredShipments);
        kpis.put("totalOrders", totalOrders);
        kpis.put("deliveredOrders", deliveredOrders);
        kpis.put("totalInventorySkus", totalInventory);
        kpis.put("lowStockSkus", lowStock);
        kpis.put("outOfStockSkus", outOfStock);
        kpis.put("slaRiskShipments", activeShipments > 50 ? activeShipments - 50 : 0);
        return ResponseEntity.ok(kpis);
    }

    @GetMapping("/events")
    @Operation(summary = "Get recent telemetry event stream")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<Map<String, Object>>> getEvents() {
        Instant since = Instant.now().minus(24, ChronoUnit.HOURS);
        List<TelemetryEvent.Type> types = List.of(Type.values());
        List<Map<String, Object>> events = telemetryRepository.findTop50ByOrderByTimestampDesc().stream()
                .map(e -> {
                    Map<String, Object> map = new HashMap<>();
                    map.put("id", e.getId());
                    map.put("type", e.getType().name());
                    map.put("description", e.getDescription());
                    map.put("entityId", e.getEntityId());
                    map.put("timestamp", e.getTimestamp());
                    return map;
                })
                .collect(java.util.stream.Collectors.toList());
        return ResponseEntity.ok(events);
    }
}
