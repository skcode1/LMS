package com.example.demo.controller;

import com.example.demo.dto.VehicleDto;
import com.example.demo.entity.Vehicle;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.security.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/vehicles")
@Tag(name = "Vehicles", description = "Fleet vehicle directory")
public class VehicleController {

    private final VehicleRepository vehicleRepository;

    public VehicleController(VehicleRepository vehicleRepository) {
        this.vehicleRepository = vehicleRepository;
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
