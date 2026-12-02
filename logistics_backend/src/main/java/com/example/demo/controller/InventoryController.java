package com.example.demo.controller;

import com.example.demo.dto.InventoryItemDto;
import com.example.demo.dto.InventoryItemCreateRequest;
import com.example.demo.dto.PageResponse;
import com.example.demo.service.InventoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/inventory")
@Tag(name = "Inventory", description = "Stock ledger and inventory management")
public class InventoryController {

    private final InventoryService inventoryService;

    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @GetMapping
    @Operation(summary = "List inventory items with pagination and search")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<PageResponse<InventoryItemDto>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String stockStatus,
            @PageableDefault(page = 0, size = 20, sort = "createdAt") org.springframework.data.domain.Pageable pageable,
            @RequestParam(defaultValue = "createdAt") String sort,
            @RequestParam(defaultValue = "desc") String dir) {
        if (stockStatus != null) {
            return ResponseEntity.ok(inventoryService.findByStockStatus(stockStatus,
                    pageable.getPageNumber(), pageable.getPageSize()));
        }
        if (category != null) {
            return ResponseEntity.ok(inventoryService.findByCategory(category,
                    pageable.getPageNumber(), pageable.getPageSize()));
        }
        if (keyword != null && !keyword.isBlank()) {
            return ResponseEntity.ok(inventoryService.search(keyword,
                    pageable.getPageNumber(), pageable.getPageSize()));
        }
        return ResponseEntity.ok(inventoryService.findAll(
                pageable.getPageNumber(), pageable.getPageSize(), sort, dir));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get inventory item by ID")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<InventoryItemDto> getById(@PathVariable Long id) {
        return ResponseEntity.ok(inventoryService.findById(id));
    }

    @PostMapping
    @Operation(summary = "Create a new inventory item")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<InventoryItemDto> create(@Valid @RequestBody InventoryItemCreateRequest request) {
        return ResponseEntity.ok(inventoryService.create(request));
    }

    @PatchMapping("/{id}/stock")
    @Operation(summary = "Update inventory stock level")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<InventoryItemDto> updateStock(@PathVariable Long id,
                                                        @RequestParam Integer stock) {
        return ResponseEntity.ok(inventoryService.updateStock(id, stock));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an inventory item")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        inventoryService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
