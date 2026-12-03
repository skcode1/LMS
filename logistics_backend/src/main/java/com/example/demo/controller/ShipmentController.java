package com.example.demo.controller;

import com.example.demo.dto.EtaResult;
import com.example.demo.dto.PageResponse;
import com.example.demo.dto.ShipmentDto;
import com.example.demo.dto.ShipmentCreateRequest;
import com.example.demo.service.MonteCarloEtaService;
import com.example.demo.service.ShipmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/shipments")
@Tag(name = "Shipments", description = "Shipment tracking and dispatch management")
public class ShipmentController {

    private final ShipmentService shipmentService;
    private final MonteCarloEtaService etaService;

    public ShipmentController(ShipmentService shipmentService, MonteCarloEtaService etaService) {
        this.shipmentService = shipmentService;
        this.etaService = etaService;
    }

    @GetMapping
    @Operation(summary = "List shipments with pagination and search")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<PageResponse<ShipmentDto>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @PageableDefault(page = 0, size = 20, sort = "createdAt") Pageable pageable,
            @RequestParam(defaultValue = "createdAt") String sort,
            @RequestParam(defaultValue = "desc") String dir) {
        if (status != null) {
            return ResponseEntity.ok(shipmentService.findByStatus(status,
                    pageable.getPageNumber(), pageable.getPageSize()));
        }
        if (keyword != null && !keyword.isBlank()) {
            return ResponseEntity.ok(shipmentService.search(keyword,
                    pageable.getPageNumber(), pageable.getPageSize()));
        }
        return ResponseEntity.ok(shipmentService.findAll(
                pageable.getPageNumber(), pageable.getPageSize(), sort, dir));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get shipment by ID")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ShipmentDto> getById(@PathVariable Long id) {
        return ResponseEntity.ok(shipmentService.findById(id));
    }

    @GetMapping("/{id}/eta")
    @Operation(summary = "Run Monte Carlo ETA simulation for a shipment")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<EtaResult> getShipmentEta(@PathVariable Long id,
                                                    @RequestParam(required = false) Integer simulations,
                                                    @RequestParam(required = false) Long seed) {
        return ResponseEntity.ok(etaService.simulateForShipment(id, simulations, seed));
    }

    @PostMapping
    @Operation(summary = "Create a new shipment")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<ShipmentDto> create(@Valid @RequestBody ShipmentCreateRequest request) {
        return ResponseEntity.ok(shipmentService.create(request));
    }

    @PatchMapping("/{id}/progress")
    @Operation(summary = "Update shipment progress (0-100)")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<ShipmentDto> updateProgress(@PathVariable Long id,
                                                      @RequestParam Integer progress) {
        return ResponseEntity.ok(shipmentService.updateProgress(id, progress));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Update shipment status")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<ShipmentDto> updateStatus(@PathVariable Long id,
                                                    @RequestParam String status) {
        return ResponseEntity.ok(shipmentService.updateStatus(id, status));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a shipment")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        shipmentService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
