package com.example.demo.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tracking")
@Tag(name = "Tracking", description = "Shipment tracking health endpoint")
public class TrackingController {

    @GetMapping("/status")
    @Operation(summary = "Tracking service health check")
    @PreAuthorize("permitAll()")
    public ResponseEntity<String> status() {
        return ResponseEntity.ok("tracking service is up");
    }
}
