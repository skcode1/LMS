package com.example.demo.controller;

import com.example.demo.dto.CustomerCatalogItemDto;
import com.example.demo.dto.LocationDto;
import com.example.demo.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/customer")
@Tag(name = "Customer Catalog", description = "Read-only product catalog and destination hubs for customer ordering")
public class CustomerCatalogController {

    private final OrderService orderService;

    public CustomerCatalogController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping("/catalog")
    @Operation(summary = "List available inventory catalog items for customer ordering")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'ADMIN', 'OPERATOR')")
    public ResponseEntity<List<CustomerCatalogItemDto>> getCatalog() {
        return ResponseEntity.ok(orderService.getCustomerCatalog());
    }

    @GetMapping("/hubs")
    @Operation(summary = "List sanitized destination hub cities for customer ordering")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'ADMIN', 'OPERATOR')")
    public ResponseEntity<List<LocationDto>> getHubs() {
        return ResponseEntity.ok(orderService.getCustomerHubs());
    }
}
