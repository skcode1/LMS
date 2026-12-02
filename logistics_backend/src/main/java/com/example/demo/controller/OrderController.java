package com.example.demo.controller;

import com.example.demo.dto.OrderDto;
import com.example.demo.dto.OrderCreateRequest;
import com.example.demo.dto.OrderStatusUpdateRequest;
import com.example.demo.dto.PageResponse;
import com.example.demo.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
@Tag(name = "Orders", description = "Order and dispatch ledger management")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    @Operation(summary = "List orders with pagination and search")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<PageResponse<OrderDto>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @PageableDefault(page = 0, size = 20, sort = "createdAt") org.springframework.data.domain.Pageable pageable,
            @RequestParam(defaultValue = "createdAt") String sort,
            @RequestParam(defaultValue = "desc") String dir) {
        if (status != null) {
            return ResponseEntity.ok(orderService.findByStatus(status,
                    pageable.getPageNumber(), pageable.getPageSize()));
        }
        if (keyword != null && !keyword.isBlank()) {
            return ResponseEntity.ok(orderService.search(keyword,
                    pageable.getPageNumber(), pageable.getPageSize()));
        }
        return ResponseEntity.ok(orderService.findAll(
                pageable.getPageNumber(), pageable.getPageSize(), sort, dir));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get order by ID")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<OrderDto> getById(@PathVariable Long id) {
        return ResponseEntity.ok(orderService.findById(id));
    }

    @PostMapping
    @Operation(summary = "Create a new order")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<OrderDto> create(@Valid @RequestBody OrderCreateRequest request) {
        return ResponseEntity.ok(orderService.create(request));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Update order status")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<OrderDto> updateStatus(@PathVariable Long id,
                                                 @Valid @RequestBody OrderStatusUpdateRequest request) {
        return ResponseEntity.ok(orderService.updateStatus(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an order")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        orderService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
