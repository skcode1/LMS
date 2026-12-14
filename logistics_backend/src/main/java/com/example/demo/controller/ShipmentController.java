package com.example.demo.controller;

import com.example.demo.dto.CustomerShipmentStatusRequest;
import com.example.demo.dto.EtaResult;
import com.example.demo.dto.PageResponse;
import com.example.demo.dto.PodCompletionRequest;
import com.example.demo.dto.RtoCompleteRequest;
import com.example.demo.dto.ShipmentCreateRequest;
import com.example.demo.dto.ShipmentDto;
import com.example.demo.dto.ShipmentUpdateRequest;
import com.example.demo.security.SortAllowListValidator;
import com.example.demo.service.IdempotencyService;
import com.example.demo.service.MonteCarloEtaService;
import com.example.demo.service.ShipmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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
    private final ObjectProvider<IdempotencyService> idempotencyServiceProvider;

    public ShipmentController(ShipmentService shipmentService,
                              MonteCarloEtaService etaService,
                              ObjectProvider<IdempotencyService> idempotencyServiceProvider) {
        this.shipmentService = shipmentService;
        this.etaService = etaService;
        this.idempotencyServiceProvider = idempotencyServiceProvider;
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
        Pageable validated = SortAllowListValidator.validateWithExplicitParams(
                pageable,
                sort,
                dir,
                ShipmentService.ALLOWED_SORT_FIELDS,
                Sort.by(Sort.Direction.DESC, "createdAt"),
                SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);

        if (status != null) {
            return ResponseEntity.ok(shipmentService.findByStatus(status,
                    validated.getPageNumber(), validated.getPageSize()));
        }
        if (keyword != null && !keyword.isBlank()) {
            return ResponseEntity.ok(shipmentService.search(keyword,
                    validated.getPageNumber(), validated.getPageSize()));
        }
        Sort.Order primaryOrder = validated.getSort().iterator().next();
        return ResponseEntity.ok(shipmentService.findAll(
                validated.getPageNumber(),
                validated.getPageSize(),
                primaryOrder.getProperty(),
                primaryOrder.getDirection().name().toLowerCase()));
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
    public ResponseEntity<ShipmentDto> create(
            @Valid @RequestBody ShipmentCreateRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            return idempotencyService.executeIdempotent(
                    idempotencyKey,
                    "POST",
                    "/api/shipments",
                    request,
                    ShipmentDto.class,
                    () -> shipmentService.create(request));
        }
        return ResponseEntity.ok(shipmentService.create(request));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update shipment details with optimistic version check")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<ShipmentDto> update(
            @PathVariable Long id,
            @Valid @RequestBody ShipmentUpdateRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            return idempotencyService.executeIdempotent(
                    idempotencyKey,
                    "PUT",
                    "/api/shipments/" + id,
                    request,
                    ShipmentDto.class,
                    () -> shipmentService.update(id, request));
        }
        return ResponseEntity.ok(shipmentService.update(id, request));
    }

    @PatchMapping("/{id}/progress")
    @Operation(summary = "Update shipment progress (0-100)")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<ShipmentDto> updateProgress(
            @PathVariable Long id,
            @RequestParam Integer progress,
            @RequestParam(required = false) Long version,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("id", id);
            payload.put("progress", progress);
            payload.put("version", version);
            return idempotencyService.executeIdempotent(
                    idempotencyKey,
                    "PATCH",
                    "/api/shipments/" + id + "/progress",
                    payload,
                    ShipmentDto.class,
                    () -> shipmentService.updateProgress(id, progress, version));
        }
        return ResponseEntity.ok(shipmentService.updateProgress(id, progress, version));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Update shipment status")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<ShipmentDto> updateStatus(
            @PathVariable Long id,
            @RequestParam String status,
            @RequestParam(required = false) Long version,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("id", id);
            payload.put("status", status);
            payload.put("version", version);
            return idempotencyService.executeIdempotent(
                    idempotencyKey,
                    "PATCH",
                    "/api/shipments/" + id + "/status",
                    payload,
                    ShipmentDto.class,
                    () -> shipmentService.updateStatus(id, status, version));
        }
        return ResponseEntity.ok(shipmentService.updateStatus(id, status, version));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a shipment")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(
            @PathVariable Long id,
            @RequestParam(required = false) Long version,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("id", id);
            payload.put("version", version);
            return idempotencyService.executeVoidIdempotent(
                    idempotencyKey,
                    "DELETE",
                    "/api/shipments/" + id,
                    payload,
                    () -> shipmentService.delete(id, version));
        }
        shipmentService.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/pod")
    @Operation(summary = "Operator/Operator complete Proof-of-Delivery (POD) for a shipment")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<ShipmentDto> completePod(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) PodCompletionRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        PodCompletionRequest safeRequest = request != null ? request : new PodCompletionRequest();
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("id", id);
            payload.put("podNotes", safeRequest.getPodNotes());
            return idempotencyService.executeIdempotent(
                    idempotencyKey,
                    "POST",
                    "/api/shipments/" + id + "/pod",
                    payload,
                    ShipmentDto.class,
                    () -> shipmentService.completePod(id, safeRequest.getPodNotes()));
        }
        return ResponseEntity.ok(shipmentService.completePod(id, safeRequest.getPodNotes()));
    }

    @PostMapping("/{id}/rto/complete")
    @Operation(summary = "Operator/Operator complete Return-to-Origin (RTO) for a shipment")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<ShipmentDto> completeRto(
            @PathVariable Long id,
            @RequestParam(required = false) Long version,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("id", id);
            payload.put("version", version);
            return idempotencyService.executeIdempotent(
                    idempotencyKey,
                    "POST",
                    "/api/shipments/" + id + "/rto/complete",
                    payload,
                    ShipmentDto.class,
                    () -> shipmentService.completeRto(id));
        }
        return ResponseEntity.ok(shipmentService.completeRto(id));
    }
}
