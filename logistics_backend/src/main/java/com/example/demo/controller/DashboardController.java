package com.example.demo.controller;

import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.repository.LocationRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.repository.TelemetryEventRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.entity.TelemetryEvent;
import com.example.demo.security.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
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
    private final LocationRepository locationRepository;
    private final VehicleRepository vehicleRepository;

    public DashboardController(ShipmentRepository shipmentRepository,
                               OrderRepository orderRepository,
                               InventoryItemRepository inventoryRepository,
                               TelemetryEventRepository telemetryRepository) {
        this(shipmentRepository, orderRepository, inventoryRepository, telemetryRepository, null, null);
    }

    @Autowired
    public DashboardController(ShipmentRepository shipmentRepository,
                               OrderRepository orderRepository,
                               InventoryItemRepository inventoryRepository,
                               TelemetryEventRepository telemetryRepository,
                               LocationRepository locationRepository,
                               VehicleRepository vehicleRepository) {
        this.shipmentRepository = shipmentRepository;
        this.orderRepository = orderRepository;
        this.inventoryRepository = inventoryRepository;
        this.telemetryRepository = telemetryRepository;
        this.locationRepository = locationRepository;
        this.vehicleRepository = vehicleRepository;
    }

    @GetMapping("/kpis")
    @Operation(summary = "Get live KPI metrics")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<Map<String, Object>> getKpis() {
        return ResponseEntity.ok(buildSummaryMetrics());
    }

    @GetMapping("/summary")
    @Operation(summary = "Get empty-safe dashboard summary metrics")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<Map<String, Object>> getSummary() {
        return ResponseEntity.ok(buildSummaryMetrics());
    }

    private Map<String, Object> buildSummaryMetrics() {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        com.example.demo.security.CustomUserDetails currentUser = TenantContext.resolveCurrentUser();
        if (currentUser != null && currentUser.getUser() != null
                && currentUser.getUser().getRole() == com.example.demo.entity.User.Role.CUSTOMER) {
            Long ownerId = currentUser.getId() != null ? currentUser.getId() : -1L;
            long activeShipments = shipmentRepository.countByOrganizationIdAndOwnerUserIdAndStatusIn(orgId, ownerId, List.of(
                    com.example.demo.entity.Shipment.Status.PENDING,
                    com.example.demo.entity.Shipment.Status.IN_TRANSIT,
                    com.example.demo.entity.Shipment.Status.OUT_FOR_DELIVERY,
                    com.example.demo.entity.Shipment.Status.DELAYED));
            long deliveredShipments = shipmentRepository.countByOrganizationIdAndOwnerUserIdAndStatus(
                    orgId, ownerId, com.example.demo.entity.Shipment.Status.DELIVERED);
            long totalOrders = orderRepository.countByOrganizationIdAndOwnerUserId(orgId, ownerId);
            long deliveredOrders = orderRepository.countByOrganizationIdAndOwnerUserIdAndStatus(
                    orgId, ownerId, com.example.demo.entity.Order.Status.DELIVERED);
            Map<String, Object> customerSummary = new HashMap<>();
            customerSummary.put("activeShipments", activeShipments);
            customerSummary.put("deliveredShipments", deliveredShipments);
            customerSummary.put("totalOrders", totalOrders);
            customerSummary.put("deliveredOrders", deliveredOrders);
            customerSummary.put("totalInventorySkus", 0L);
            customerSummary.put("lowStockSkus", 0L);
            customerSummary.put("outOfStockSkus", 0L);
            customerSummary.put("totalLocations", 0L);
            customerSummary.put("totalVehicles", 0L);
            customerSummary.put("masterDataInitialized", totalOrders > 0 || activeShipments > 0 || deliveredShipments > 0);
            customerSummary.put("slaRiskShipments", 0L);
            return customerSummary;
        }
        Map<String, Object> summary = new HashMap<>();
        long activeShipments = shipmentRepository.countByOrganizationIdAndStatusIn(orgId, List.of(
                com.example.demo.entity.Shipment.Status.PENDING,
                com.example.demo.entity.Shipment.Status.IN_TRANSIT,
                com.example.demo.entity.Shipment.Status.OUT_FOR_DELIVERY,
                com.example.demo.entity.Shipment.Status.DELAYED));
        long deliveredShipments = shipmentRepository.countByOrganizationIdAndStatus(
                orgId, com.example.demo.entity.Shipment.Status.DELIVERED);
        long totalOrders = orderRepository.countByOrganizationId(orgId);
        long deliveredOrders = orderRepository.countByOrganizationIdAndStatus(
                orgId, com.example.demo.entity.Order.Status.DELIVERED);
        long totalInventory = inventoryRepository.countByOrganizationId(orgId);
        long lowStock = inventoryRepository.countByOrganizationIdAndStockStatus(
                orgId, com.example.demo.entity.InventoryItem.StockStatus.LOW_STOCK);
        long outOfStock = inventoryRepository.countByOrganizationIdAndStockStatus(
                orgId, com.example.demo.entity.InventoryItem.StockStatus.OUT_OF_STOCK);
        long totalLocations = locationRepository != null ? locationRepository.countByOrganizationId(orgId) : 0L;
        long totalVehicles = vehicleRepository != null ? vehicleRepository.countByOrganizationId(orgId) : 0L;

        summary.put("activeShipments", activeShipments);
        summary.put("deliveredShipments", deliveredShipments);
        summary.put("totalOrders", totalOrders);
        summary.put("deliveredOrders", deliveredOrders);
        summary.put("totalInventorySkus", totalInventory);
        summary.put("lowStockSkus", lowStock);
        summary.put("outOfStockSkus", outOfStock);
        summary.put("totalLocations", totalLocations);
        summary.put("totalVehicles", totalVehicles);
        summary.put("masterDataInitialized", totalLocations > 0 || totalVehicles > 0 || totalInventory > 0);
        summary.put("slaRiskShipments", activeShipments > 50 ? activeShipments - 50 : 0);
        return summary;
    }

    @GetMapping("/events")
    @Operation(summary = "Get recent telemetry event stream")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<List<Map<String, Object>>> getEvents() {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        List<Map<String, Object>> events = telemetryRepository.findTop50ByOrganizationIdOrderByTimestampDesc(orgId).stream()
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
