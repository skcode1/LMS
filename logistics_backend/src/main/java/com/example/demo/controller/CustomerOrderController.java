package com.example.demo.controller;

import com.example.demo.dto.OrderCreateRequest;
import com.example.demo.dto.OrderDto;
import com.example.demo.service.IdempotencyService;
import com.example.demo.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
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

    @PostMapping
    @Operation(summary = "Place a new customer order scoped to caller ownership in DEFAULT organization")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<OrderDto> createCustomerOrder(
            @Valid @RequestBody OrderCreateRequest request,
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
}
