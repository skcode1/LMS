package com.example.demo.controller;

import com.example.demo.routing.OsrmClient;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/routes")
@Tag(name = "Routing", description = "OSRM-backed route calculation")
public class RouteController {

    private final OsrmClient osrmClient;

    public RouteController(OsrmClient osrmClient) {
        this.osrmClient = osrmClient;
    }

    @GetMapping
    @Operation(summary = "Calculate driving route between two points")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<OsrmClient.RouteResponse> getRoute(
            @RequestParam double sourceLng,
            @RequestParam double sourceLat,
            @RequestParam double destLng,
            @RequestParam double destLat) {
        OsrmClient.RouteResponse route = osrmClient.getRoute(sourceLng, sourceLat, destLng, destLat);
        return ResponseEntity.ok(route);
    }
}
