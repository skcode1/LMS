package com.example.demo.controller;

import com.example.demo.dto.DeliveryPartnerDto;
import com.example.demo.dto.DeliveryPartnerRequest;
import com.example.demo.service.DeliveryPartnerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/delivery-partners")
@Tag(name = "Delivery Partners", description = "Third-party and captive delivery partner management")
public class DeliveryPartnerController {

    private final DeliveryPartnerService deliveryPartnerService;

    public DeliveryPartnerController(DeliveryPartnerService deliveryPartnerService) {
        this.deliveryPartnerService = deliveryPartnerService;
    }

    @GetMapping
    @Operation(summary = "List delivery partners for caller organization")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<List<DeliveryPartnerDto>> list(
            @RequestParam(defaultValue = "false") boolean activeOnly) {
        return ResponseEntity.ok(deliveryPartnerService.listPartners(activeOnly));
    }

    @PostMapping
    @Operation(summary = "Register a new delivery partner")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<DeliveryPartnerDto> create(@Valid @RequestBody DeliveryPartnerRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(deliveryPartnerService.create(request));
    }

    @PostMapping("/import")
    @Operation(summary = "Bulk import delivery partners from JSON array")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<List<DeliveryPartnerDto>> importPartners(
            @Valid @RequestBody List<DeliveryPartnerRequest> requests) {
        List<DeliveryPartnerDto> imported = deliveryPartnerService.importPartners(requests);
        return ResponseEntity.status(HttpStatus.CREATED).body(imported);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update an existing delivery partner")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<DeliveryPartnerDto> update(
            @PathVariable Long id,
            @Valid @RequestBody DeliveryPartnerRequest request) {
        return ResponseEntity.ok(deliveryPartnerService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a delivery partner")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<Void> delete(
            @PathVariable Long id,
            @RequestParam(required = false) Long version) {
        deliveryPartnerService.delete(id, version);
        return ResponseEntity.noContent().build();
    }
}
