package com.example.demo.controller;

import com.example.demo.dto.LocationDto;
import com.example.demo.entity.Location;
import com.example.demo.repository.LocationRepository;
import com.example.demo.security.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/locations")
@Tag(name = "Locations", description = "Geocoding location lookup")
public class LocationController {

    private final LocationRepository locationRepository;

    public LocationController(LocationRepository locationRepository) {
        this.locationRepository = locationRepository;
    }

    @GetMapping
    @Operation(summary = "List all locations or look up a location by city (geocoding)")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<?> findByCity(@RequestParam(required = false) String city) {
        if (city == null || city.isBlank()) {
            return listAll();
        }
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Location loc = locationRepository.findByCityIgnoreCaseAndOrganizationId(city, orgId)
                .orElseThrow(() -> new IllegalArgumentException("Location not found: " + city));
        return ResponseEntity.ok(toDto(loc));
    }

    @GetMapping("/all")
    @Operation(summary = "List all known locations")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<List<LocationDto>> listAll() {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        List<LocationDto> dtos = locationRepository.findByOrganizationId(orgId).stream()
                .map(this::toDto)
                .collect(Collectors.toList());
        return ResponseEntity.ok(dtos);
    }

    private LocationDto toDto(Location loc) {
        LocationDto dto = new LocationDto();
        dto.setCode(loc.getCode());
        dto.setName(loc.getName());
        dto.setHubType(loc.getHubType() != null ? loc.getHubType().name() : null);
        dto.setCity(loc.getCity());
        dto.setState(loc.getState());
        dto.setLatitude(loc.getLatitude());
        dto.setLongitude(loc.getLongitude());
        dto.setCountry(loc.getCountry());
        dto.setVersion(loc.getVersion());
        return dto;
    }
}
