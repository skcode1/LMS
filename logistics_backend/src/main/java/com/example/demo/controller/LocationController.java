package com.example.demo.controller;

import com.example.demo.dto.LocationDto;
import com.example.demo.dto.LocationUpsertRequest;
import com.example.demo.entity.Location;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.exception.StaleStateConflictException;
import com.example.demo.repository.LocationRepository;
import com.example.demo.security.TenantContext;
import com.example.demo.service.OperationalAuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/locations")
@Tag(name = "Locations", description = "Geocoding location and hub directory management")
public class LocationController {

    private final LocationRepository locationRepository;
    private OperationalAuditService operationalAuditService;

    public LocationController(LocationRepository locationRepository) {
        this.locationRepository = locationRepository;
    }

    @Autowired(required = false)
    public void setOperationalAuditService(OperationalAuditService operationalAuditService) {
        this.operationalAuditService = operationalAuditService;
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

    @PostMapping
    @Operation(summary = "Create a new hub location for caller organization")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ResponseEntity<LocationDto> create(@Valid @RequestBody LocationUpsertRequest request) {
        if (request.getCode() == null || request.getCode().isBlank()) {
            throw new IllegalArgumentException("Hub code is required");
        }
        if (request.getCity() == null || request.getCity().isBlank()) {
            throw new IllegalArgumentException("City is required");
        }
        if (request.getRegion() == null || request.getRegion().isBlank()) {
            throw new IllegalArgumentException("Region/state is required");
        }
        if (request.getLatitude() == null || request.getLatitude() < -90.0 || request.getLatitude() > 90.0) {
            throw new IllegalArgumentException("Latitude must be between -90 and 90");
        }
        if (request.getLongitude() == null || request.getLongitude() < -180.0 || request.getLongitude() > 180.0) {
            throw new IllegalArgumentException("Longitude must be between -180 and 180");
        }
        String orgId = TenantContext.resolveCurrentOrganizationId();
        String code = request.getCode().trim().toUpperCase(Locale.ROOT);
        String city = request.getCity().trim();
        if (locationRepository.existsByCodeIgnoreCaseAndOrganizationId(code, orgId)) {
            throw new IllegalArgumentException("Location hub code already exists: " + code);
        }
        if (locationRepository.findByCityIgnoreCaseAndOrganizationId(city, orgId).isPresent()) {
            throw new IllegalArgumentException("Location city already exists: " + city);
        }

        Location.HubType hubType = Location.HubType.WAREHOUSE;
        if (request.getHubType() != null && !request.getHubType().isBlank()) {
            hubType = Location.HubType.valueOf(request.getHubType().trim().toUpperCase(Locale.ROOT));
        }

        Location loc = new Location(
                code,
                request.getName() != null && !request.getName().isBlank() ? request.getName().trim() : city + " Hub",
                hubType,
                city,
                request.getRegion().trim(),
                request.getLatitude(),
                request.getLongitude(),
                request.getCountry() != null && !request.getCountry().isBlank()
                        ? request.getCountry().trim().toUpperCase(Locale.ROOT)
                        : "IN"
        );
        loc.setOrganizationId(orgId);
        loc = locationRepository.saveAndFlush(loc);

        if (operationalAuditService != null) {
            operationalAuditService.recordOperation(
                    "LOCATION",
                    String.valueOf(loc.getId()),
                    "MASTER_DATA_LOCATION_CREATED",
                    null,
                    loc.getVersion(),
                    null,
                    loc.getCode(),
                    "created hub " + loc.getCode(),
                    loc.getCode(),
                    "Created hub location " + loc.getCode() + " (" + loc.getCity() + ")"
            );
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(loc));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a hub location")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ResponseEntity<Void> delete(@PathVariable Long id, @RequestParam(required = false) Long version) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Location loc = locationRepository.findById(id)
                .filter(existing -> orgId.equalsIgnoreCase(existing.getOrganizationId()))
                .orElseThrow(() -> new ResourceNotFoundException("Location not found: " + id));
        if (version != null && !version.equals(loc.getVersion())) {
            throw new StaleStateConflictException(
                    "Location " + loc.getCode() + " was modified concurrently", loc.getVersion());
        }
        String code = loc.getCode();
        Long prevVersion = loc.getVersion();
        locationRepository.delete(loc);
        locationRepository.flush();
        if (operationalAuditService != null) {
            operationalAuditService.recordOperation(
                    "LOCATION",
                    String.valueOf(id),
                    "MASTER_DATA_LOCATION_DELETED",
                    prevVersion,
                    null,
                    code,
                    null,
                    "deleted hub " + code,
                    code,
                    "Removed hub location " + code
            );
        }
        return ResponseEntity.noContent().build();
    }

    private LocationDto toDto(Location loc) {
        LocationDto dto = new LocationDto();
        dto.setId(loc.getId());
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
