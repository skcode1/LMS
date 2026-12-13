package com.example.demo.controller;

import com.example.demo.dto.PublicTrackingDto;
import com.example.demo.service.ShipmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/tracking")
@Tag(name = "Public Tracking", description = "Unauthenticated receiver-facing shipment status lookup")
public class PublicTrackingController {

    private final ShipmentService shipmentService;

    public PublicTrackingController(ShipmentService shipmentService) {
        this.shipmentService = shipmentService;
    }

    @GetMapping("/{trackingToken}")
    @Operation(summary = "Look up sanitized shipment status using an unguessable tracking token")
    @PreAuthorize("permitAll()")
    public ResponseEntity<PublicTrackingDto> trackByToken(@PathVariable String trackingToken) {
        return ResponseEntity.ok(shipmentService.findPublicTrackingByToken(trackingToken));
    }
}
