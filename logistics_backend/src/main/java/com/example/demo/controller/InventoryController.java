package com.example.demo.controller;

import com.example.demo.dto.InventoryItemCreateRequest;
import com.example.demo.dto.InventoryItemDto;
import com.example.demo.dto.InventoryItemUpdateRequest;
import com.example.demo.dto.PageResponse;
import com.example.demo.security.SortAllowListValidator;
import com.example.demo.service.IdempotencyService;
import com.example.demo.service.InventoryService;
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
@RequestMapping("/api/inventory")
@Tag(name = "Inventory", description = "Stock ledger and inventory management")
public class InventoryController {

    private final InventoryService inventoryService;
    private final ObjectProvider<IdempotencyService> idempotencyServiceProvider;

    public InventoryController(InventoryService inventoryService,
                               ObjectProvider<IdempotencyService> idempotencyServiceProvider) {
        this.inventoryService = inventoryService;
        this.idempotencyServiceProvider = idempotencyServiceProvider;
    }

    @GetMapping
    @Operation(summary = "List inventory items with pagination and search")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<PageResponse<InventoryItemDto>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String stockStatus,
            @PageableDefault(page = 0, size = 20, sort = "createdAt") Pageable pageable,
            @RequestParam(defaultValue = "createdAt") String sort,
            @RequestParam(defaultValue = "desc") String dir) {
        Pageable validated = SortAllowListValidator.validateWithExplicitParams(
                pageable,
                sort,
                dir,
                InventoryService.ALLOWED_SORT_FIELDS,
                Sort.by(Sort.Direction.DESC, "createdAt"),
                SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);

        if (stockStatus != null) {
            return ResponseEntity.ok(inventoryService.findByStockStatus(stockStatus,
                    validated.getPageNumber(), validated.getPageSize()));
        }
        if (category != null) {
            return ResponseEntity.ok(inventoryService.findByCategory(category,
                    validated.getPageNumber(), validated.getPageSize()));
        }
        if (keyword != null && !keyword.isBlank()) {
            return ResponseEntity.ok(inventoryService.search(keyword,
                    validated.getPageNumber(), validated.getPageSize()));
        }
        Sort.Order primaryOrder = validated.getSort().iterator().next();
        return ResponseEntity.ok(inventoryService.findAll(
                validated.getPageNumber(),
                validated.getPageSize(),
                primaryOrder.getProperty(),
                primaryOrder.getDirection().name().toLowerCase()));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get inventory item by ID")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<InventoryItemDto> getById(@PathVariable Long id) {
        return ResponseEntity.ok(inventoryService.findById(id));
    }

    @PostMapping
    @Operation(summary = "Create a new inventory item")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<InventoryItemDto> create(
            @Valid @RequestBody InventoryItemCreateRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            return idempotencyService.executeIdempotent(
                    idempotencyKey, "POST", "/api/inventory", request, InventoryItemDto.class,
                    () -> inventoryService.create(request));
        }
        return ResponseEntity.ok(inventoryService.create(request));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update inventory item price, warehouse hub, metadata, and stock")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<InventoryItemDto> update(
            @PathVariable Long id,
            @Valid @RequestBody InventoryItemUpdateRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            return idempotencyService.executeIdempotent(
                    idempotencyKey, "PUT", "/api/inventory/" + id, request, InventoryItemDto.class,
                    () -> inventoryService.updateItem(id, request));
        }
        return ResponseEntity.ok(inventoryService.updateItem(id, request));
    }

    @PatchMapping("/{id}/stock")
    @Operation(summary = "Update inventory stock level with optional expected version check")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<InventoryItemDto> updateStock(
            @PathVariable Long id,
            @RequestParam Integer stock,
            @RequestParam(required = false) Long version,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("id", id);
            payload.put("stock", stock);
            payload.put("version", version);
            return idempotencyService.executeIdempotent(
                    idempotencyKey, "PATCH", "/api/inventory/" + id + "/stock", payload, InventoryItemDto.class,
                    () -> inventoryService.updateStock(id, stock, version));
        }
        return ResponseEntity.ok(inventoryService.updateStock(id, stock, version));
    }

    @PatchMapping("/{id}/deduct")
    @Operation(summary = "Atomically deduct stock units under pessimistic lock")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<InventoryItemDto> deductStock(
            @PathVariable Long id,
            @RequestParam Integer quantity,
            @RequestParam(required = false) Long version,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        int qty = quantity != null ? quantity : 0;
        IdempotencyService idempotencyService = idempotencyServiceProvider.getIfAvailable();
        if (idempotencyService != null) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("id", id);
            payload.put("quantity", qty);
            payload.put("version", version);
            return idempotencyService.executeIdempotent(
                    idempotencyKey, "PATCH", "/api/inventory/" + id + "/deduct", payload, InventoryItemDto.class,
                    () -> inventoryService.deductStock(id, qty, version));
        }
        return ResponseEntity.ok(inventoryService.deductStock(id, qty, version));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an inventory item")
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
                    idempotencyKey, "DELETE", "/api/inventory/" + id, payload,
                    () -> inventoryService.delete(id, version));
        }
        inventoryService.delete(id, version);
        return ResponseEntity.noContent().build();
    }
}
