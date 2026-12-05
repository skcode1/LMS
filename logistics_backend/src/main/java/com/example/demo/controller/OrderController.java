package com.example.demo.controller;

import com.example.demo.dto.OrderCreateRequest;
import com.example.demo.dto.OrderDto;
import com.example.demo.dto.OrderStatusUpdateRequest;
import com.example.demo.dto.PageResponse;
import com.example.demo.security.SortAllowListValidator;
import com.example.demo.service.IdempotencyService;
import com.example.demo.service.OrderService;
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
@RequestMapping("/api/orders")
@Tag(name = "Orders", description = "Order and dispatch ledger management")
public class OrderController {

    private final OrderService orderService;
    private final ObjectProvider<IdempotencyService> idempotencyServiceProvider;

    public OrderController(OrderService orderService,
                           ObjectProvider<IdempotencyService> idempotencyServiceProvider) {
        this.orderService = orderService;
        this.idempotencyServiceProvider = idempotencyServiceProvider;
    }

    @GetMapping
    @Operation(summary = "List orders with pagination and search")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<PageResponse<OrderDto>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @PageableDefault(page = 0, size = 20, sort = "createdAt") Pageable pageable,
            @RequestParam(defaultValue = "createdAt") String sort,
            @RequestParam(defaultValue = "desc") String dir) {
        Pageable validated = SortAllowListValidator.validateWithExplicitParams(
                pageable,
                sort,
                dir,
                OrderService.ALLOWED_SORT_FIELDS,
                Sort.by(Sort.Direction.DESC, "createdAt"),
                SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);

        if (status != null) {
            return ResponseEntity.ok(orderService.findByStatus(status,
                    validated.getPageNumber(), validated.getPageSize()));
        }
        if (keyword != null && !keyword.isBlank()) {
            return ResponseEntity.ok(orderService.search(keyword,
                    validated.getPageNumber(), validated.getPageSize()));
        }
        Sort.Order primaryOrder = validated.getSort().iterator().next();
        return ResponseEntity.ok(orderService.findAll(
                validated.getPageNumber(),
                validated.getPageSize(),
                primaryOrder.getProperty(),
                primaryOrder.getDirection().name().toLowerCase()));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get order by ID")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<OrderDto> getById(@PathVariable Long id) {
        return ResponseEntity.ok(orderService.findById(id));
    }

    @PostMapping
    @Operation(summary = "Create a new order with atomic stock reservation")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<OrderDto> create(
            @Valid @RequestBody OrderCreateRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            return idempotencyService.executeIdempotent(
                    idempotencyKey,
                    "POST",
                    "/api/orders",
                    request,
                    OrderDto.class,
                    () -> orderService.create(request));
        }
        return ResponseEntity.ok(orderService.create(request));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Update order status with optimistic version check")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<OrderDto> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody OrderStatusUpdateRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            return idempotencyService.executeIdempotent(
                    idempotencyKey,
                    "PATCH",
                    "/api/orders/" + id + "/status",
                    request,
                    OrderDto.class,
                    () -> orderService.updateStatus(id, request));
        }
        return ResponseEntity.ok(orderService.updateStatus(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an order")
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
                    "/api/orders/" + id,
                    payload,
                    () -> orderService.delete(id, version));
        }
        orderService.delete(id, version);
        return ResponseEntity.noContent().build();
    }
}
