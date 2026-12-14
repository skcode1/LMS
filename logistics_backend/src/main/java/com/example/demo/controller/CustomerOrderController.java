package com.example.demo.controller;

import com.example.demo.dto.CustomerOrderRequest;
import com.example.demo.dto.OrderCancelRequest;
import com.example.demo.dto.OrderDto;
import com.example.demo.dto.OrderRadialTelemetryResponse;
import com.example.demo.service.IdempotencyService;
import com.example.demo.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/customer/orders")
@Tag(name = "Customer Orders", description = "Customer self-service shipment order placement")
public class CustomerOrderController {

    private final OrderService orderService;
    private final ObjectProvider<IdempotencyService> idempotencyServiceProvider;

    public CustomerOrderController(OrderService orderService,
                                   ObjectProvider<IdempotencyService> idempotencyServiceProvider) {
        this.orderService = orderService;
        this.idempotencyServiceProvider = idempotencyServiceProvider;
    }

    @GetMapping("/telemetry")
    @Operation(summary = "Get real-time radial order telemetry scoped to the authenticated customer")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<OrderRadialTelemetryResponse> getCustomerTelemetry() {
        return ResponseEntity.ok(orderService.getOrderRadialTelemetry(true));
    }

    @PostMapping
    @Operation(summary = "Place a new customer order scoped to caller ownership and organization")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<OrderDto> createCustomerOrder(
            @Valid @RequestBody CustomerOrderRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            OrderDto body = idempotencyService.executeIdempotent(
                    idempotencyKey,
                    "POST",
                    "/api/customer/orders",
                    request,
                    OrderDto.class,
                    () -> orderService.createCustomerOrder(request)).getBody();
            return ResponseEntity.status(HttpStatus.CREATED).body(body);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(orderService.createCustomerOrder(request));
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel an owned customer order and release reserved stock")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<OrderDto> cancelCustomerOrder(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) OrderCancelRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        OrderCancelRequest safeRequest = request != null ? request : new OrderCancelRequest();
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            return idempotencyService.executeIdempotent(
                    idempotencyKey,
                    "POST",
                    "/api/customer/orders/" + id + "/cancel",
                    safeRequest,
                    OrderDto.class,
                    () -> orderService.cancelOrder(id, safeRequest, true));
        }
        return ResponseEntity.ok(orderService.cancelOrder(id, safeRequest, true));
    }

    @PostMapping("/{id}/confirm-delivery")
    @Operation(summary = "Confirm delivery of an owned in-transit customer order")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<OrderDto> confirmCustomerDelivery(
            @PathVariable Long id,
            @RequestParam(required = false) Long version,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            java.util.Map<String, Object> payload = new java.util.LinkedHashMap<>();
            payload.put("id", id);
            payload.put("version", version);
            return idempotencyService.executeIdempotent(
                    idempotencyKey,
                    "POST",
                    "/api/customer/orders/" + id + "/confirm-delivery",
                    payload,
                    OrderDto.class,
                    () -> orderService.confirmDelivery(id, version, true));
        }
        return ResponseEntity.ok(orderService.confirmDelivery(id, version, true));
    }
}
