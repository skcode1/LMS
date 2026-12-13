package com.example.demo.controller;

import com.example.demo.dto.CustomerShipmentStatusRequest;
import com.example.demo.dto.ShipmentDto;
import com.example.demo.service.IdempotencyService;
import com.example.demo.service.ShipmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/customer/shipments")
@Tag(name = "Customer Shipments", description = "Customer-scoped shipment cancellation and delivery confirmation")
public class CustomerShipmentController {

    private final ShipmentService shipmentService;
    private final ObjectProvider<IdempotencyService> idempotencyServiceProvider;

    public CustomerShipmentController(ShipmentService shipmentService,
                                      ObjectProvider<IdempotencyService> idempotencyServiceProvider) {
        this.shipmentService = shipmentService;
        this.idempotencyServiceProvider = idempotencyServiceProvider;
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Cancel a pending/in-transit shipment or confirm delivery for an owned customer shipment")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<ShipmentDto> updateCustomerShipmentStatus(
            @PathVariable Long id,
            @Valid @RequestBody CustomerShipmentStatusRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            return idempotencyService.executeIdempotent(
                    idempotencyKey,
                    "PATCH",
                    "/api/customer/shipments/" + id + "/status",
                    request,
                    ShipmentDto.class,
                    () -> shipmentService.updateCustomerShipmentStatus(id, request));
        }
        return ResponseEntity.ok(shipmentService.updateCustomerShipmentStatus(id, request));
    }
}
