package com.example.demo.controller;

import com.example.demo.dto.VehicleDto;
import com.example.demo.dto.VehicleUpsertRequest;
import com.example.demo.entity.Vehicle;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.exception.StaleStateConflictException;
import com.example.demo.repository.LocationRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.security.TenantContext;
import com.example.demo.service.OperationalAuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Locale;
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
@RequestMapping("/api/vehicles")
@Tag(name = "Vehicles", description = "Fleet vehicle directory")
public class VehicleController {

    private final VehicleRepository vehicleRepository;
    private LocationRepository locationRepository;
    private OperationalAuditService operationalAuditService;

    public VehicleController(VehicleRepository vehicleRepository) {
        this.vehicleRepository = vehicleRepository;
    }

    @Autowired(required = false)
    public void setLocationRepository(LocationRepository locationRepository) {
        this.locationRepository = locationRepository;
    }

    @Autowired(required = false)
    public void setOperationalAuditService(OperationalAuditService operationalAuditService) {
        this.operationalAuditService = operationalAuditService;
    }

    @GetMapping
    @Operation(summary = "List registered fleet vehicles")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<List<VehicleDto>> listAll() {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        List<VehicleDto> dtos = vehicleRepository.findByOrganizationId(orgId).stream()
                .map(this::toDto)
                .toList();
        return ResponseEntity.ok(dtos);
    }

    @PostMapping
    @Operation(summary = "Register a new fleet vehicle for caller organization")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    @Transactional
    public ResponseEntity<VehicleDto> create(@Valid @RequestBody VehicleUpsertRequest request) {
        if (request.getVehicleCode() == null || request.getVehicleCode().isBlank()) {
            throw new IllegalArgumentException("Vehicle code is required");
        }
        if (request.getRegistrationNumber() == null || request.getRegistrationNumber().isBlank()) {
            throw new IllegalArgumentException("Registration number is required");
        }
        if (request.getDriverName() == null || request.getDriverName().isBlank()) {
            throw new IllegalArgumentException("Driver name is required");
        }
        if (request.getCapacityKg() != null && request.getCapacityKg().signum() <= 0) {
            throw new IllegalArgumentException("Capacity (kg) must be positive");
        }
        String orgId = TenantContext.resolveCurrentOrganizationId();
        String code = request.getVehicleCode().trim().toUpperCase(Locale.ROOT);
        if (vehicleRepository.findByVehicleCodeIgnoreCaseAndOrganizationId(code, orgId).isPresent()) {
            throw new IllegalArgumentException("Vehicle code already exists: " + code);
        }
        String regNo = request.getRegistrationNumber().trim().toUpperCase(Locale.ROOT);
        if (vehicleRepository.findByRegistrationNumberIgnoreCaseAndOrganizationId(regNo, orgId).isPresent()) {
            throw new IllegalArgumentException("Vehicle registration number already exists: " + regNo);
        }
        String homeHub = request.getHomeHubCode() != null ? request.getHomeHubCode().trim().toUpperCase(Locale.ROOT) : null;
        if (homeHub != null && !homeHub.isBlank() && locationRepository != null
                && !locationRepository.existsByCodeIgnoreCaseAndOrganizationId(homeHub, orgId)) {
            throw new ResourceNotFoundException("Home hub code not found in organization: " + homeHub);
        }

        Vehicle v = new Vehicle(code, request.getDriverName().trim(),
                request.getPhone() != null && !request.getPhone().isBlank() ? request.getPhone().trim() : null);
        v.setOrganizationId(orgId);
        v.setRegistrationNumber(regNo);
        String vehicleClass = request.getVehicleClass() != null && !request.getVehicleClass().isBlank()
                ? request.getVehicleClass().trim().toUpperCase(Locale.ROOT)
                : "HEAVY_TRUCK";
        v.setVehicleClass(vehicleClass);
        v.setCapacityKg(request.getCapacityKg());
        v.setHomeHubCode(homeHub);
        Vehicle.Status status = Vehicle.Status.AVAILABLE;
        if (request.getStatus() != null && !request.getStatus().isBlank()) {
            status = Vehicle.Status.valueOf(request.getStatus().trim().toUpperCase(Locale.ROOT));
        }
        v.setStatus(status);
        v = vehicleRepository.saveAndFlush(v);

        if (operationalAuditService != null) {
            operationalAuditService.recordOperation(
                    "VEHICLE",
                    String.valueOf(v.getId()),
                    "MASTER_DATA_VEHICLE_CREATED",
                    null,
                    v.getVersion(),
                    null,
                    v.getVehicleCode(),
                    "created vehicle " + v.getVehicleCode(),
                    v.getVehicleCode(),
                    "Registered fleet vehicle " + v.getVehicleCode()
            );
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(v));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Remove a fleet vehicle")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    @Transactional
    public ResponseEntity<Void> delete(@PathVariable Long id, @RequestParam(required = false) Long version) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Vehicle v = vehicleRepository.findById(id)
                .filter(existing -> orgId.equalsIgnoreCase(existing.getOrganizationId()))
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found: " + id));
        if (version != null && !version.equals(v.getVersion())) {
            throw new StaleStateConflictException(
                    "Vehicle " + v.getVehicleCode() + " was modified concurrently", v.getVersion());
        }
        String code = v.getVehicleCode();
        Long prevVersion = v.getVersion();
        vehicleRepository.delete(v);
        vehicleRepository.flush();
        if (operationalAuditService != null) {
            operationalAuditService.recordOperation(
                    "VEHICLE",
                    String.valueOf(id),
                    "MASTER_DATA_VEHICLE_DELETED",
                    prevVersion,
                    null,
                    code,
                    null,
                    "deleted vehicle " + code,
                    code,
                    "Removed fleet vehicle " + code
            );
        }
        return ResponseEntity.noContent().build();
    }

    private VehicleDto toDto(Vehicle v) {
        VehicleDto dto = new VehicleDto();
        dto.setId(v.getId());
        dto.setVehicleCode(v.getVehicleCode());
        dto.setRegistrationNumber(v.getRegistrationNumber());
        dto.setDriverName(v.getDriverName());
        dto.setVehicleClass(v.getVehicleClass());
        dto.setStatus(v.getStatus() != null ? v.getStatus().name() : null);
        dto.setPhone(v.getPhone());
        dto.setCapacityKg(v.getCapacityKg());
        dto.setHomeHubCode(v.getHomeHubCode());
        dto.setVersion(v.getVersion());
        return dto;
    }
}
