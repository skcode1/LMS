package com.example.demo.controller;

import com.example.demo.dto.CustomerDashboardAnalyticsResponse;
import com.example.demo.service.CustomerDashboardAnalyticsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/customer/dashboard")
@Tag(name = "Customer Dashboard", description = "Customer-scoped live telemetry and order analytics")
public class CustomerDashboardController {

    private final CustomerDashboardAnalyticsService analyticsService;

    public CustomerDashboardController(CustomerDashboardAnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/analytics")
    @Operation(summary = "Get aggregated order and fulfillment analytics scoped to the authenticated customer")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<CustomerDashboardAnalyticsResponse> getAnalytics(
            @RequestParam(defaultValue = "6M") String range) {
        return ResponseEntity.ok(analyticsService.getAnalytics(range));
    }
}
