package com.example.demo.service;

import com.example.demo.dto.PageResponse;
import com.example.demo.dto.ShipmentCreateRequest;
import com.example.demo.dto.ShipmentDto;
import com.example.demo.entity.Shipment;
import com.example.demo.entity.Shipment.Status;
import com.example.demo.entity.Vehicle;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.security.SortAllowListValidator;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ShipmentService {

    public static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "shipmentCode", "origin", "destination", "status", "progress", "createdAt", "updatedAt"
    );

    private final ShipmentRepository shipmentRepository;
    private final VehicleRepository vehicleRepository;
    private final ModelMapper modelMapper;
    private OperationalAuditService operationalAuditService;

    @Autowired
    public ShipmentService(ShipmentRepository shipmentRepository,
                           VehicleRepository vehicleRepository,
                           ModelMapper modelMapper) {
        this.shipmentRepository = shipmentRepository;
        this.vehicleRepository = vehicleRepository;
        this.modelMapper = modelMapper;
    }

    @Autowired(required = false)
    public void setOperationalAuditService(OperationalAuditService operationalAuditService) {
        this.operationalAuditService = operationalAuditService;
    }

    @Transactional(readOnly = true)
    public PageResponse<ShipmentDto> findAll(int page, int size, String sort, String dir) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        Sort sortObj = SortAllowListValidator.buildSort(sort, dir, ALLOWED_SORT_FIELDS, "createdAt");
        Pageable pageable = PageRequest.of(page, cappedSize, sortObj);
        Page<Shipment> shipments = shipmentRepository.findAll(pageable);
        return mapPage(shipments);
    }

    @Transactional(readOnly = true)
    public PageResponse<ShipmentDto> search(String keyword, int page, int size) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(page, cappedSize, Sort.by("createdAt").descending());
        Page<Shipment> shipments = shipmentRepository.searchByKeyword(keyword, pageable);
        return mapPage(shipments);
    }

    @Transactional(readOnly = true)
    public ShipmentDto findById(Long id) {
        Shipment shipment = shipmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + id));
        return toDto(shipment);
    }

    @Transactional(readOnly = true)
    public PageResponse<ShipmentDto> findByStatus(String status, int page, int size) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        Status s = Status.valueOf(status.toUpperCase());
        Pageable pageable = PageRequest.of(page, cappedSize, Sort.by("createdAt").descending());
        Page<Shipment> shipments = shipmentRepository.findByStatus(s, pageable);
        return mapPage(shipments);
    }

    @Transactional
    public ShipmentDto create(@Valid ShipmentCreateRequest request) {
        if (shipmentRepository.existsByShipmentCode(request.getShipmentCode())) {
            throw new IllegalArgumentException("Shipment code already exists: " + request.getShipmentCode());
        }
        Vehicle vehicle = vehicleRepository.findByVehicleCodeForUpdate(request.getVehicleCode())
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found: " + request.getVehicleCode()));
        Shipment shipment = new Shipment(request.getShipmentCode(), request.getOrigin(), request.getDestination());
        shipment.setVehicle(vehicle);
        shipment.setStatus(Status.PENDING);
        shipment.setProgress(0);
        shipment = shipmentRepository.save(shipment);

        recordAudit(
                String.valueOf(shipment.getId()),
                "CREATED",
                null,
                Map.of("shipmentCode", shipment.getShipmentCode(),
                        "vehicleCode", vehicle.getVehicleCode(),
                        "status", shipment.getStatus().name()),
                "Shipment created: " + shipment.getShipmentCode() + " assigned to " + vehicle.getVehicleCode()
        );
        return toDto(shipment);
    }

    @Transactional
    public ShipmentDto updateProgress(Long id, Integer progress) {
        Shipment shipment = shipmentRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + id));
        if (progress == null || progress < 0 || progress > 100) {
            throw new IllegalArgumentException("Progress must be between 0 and 100");
        }
        Integer prevProgress = shipment.getProgress();
        Status prevStatus = shipment.getStatus();

        shipment.setProgress(progress);
        if (progress >= 100) {
            shipment.setStatus(Status.DELIVERED);
        } else if (progress > 0) {
            shipment.setStatus(Status.IN_TRANSIT);
        }
        shipment = shipmentRepository.save(shipment);

        recordAudit(
                String.valueOf(shipment.getId()),
                prevStatus != shipment.getStatus() ? "STATUS_CHANGED" : "UPDATED",
                Map.of("progress", prevProgress, "status", prevStatus.name()),
                Map.of("progress", shipment.getProgress(), "status", shipment.getStatus().name()),
                "Shipment " + shipment.getShipmentCode() + " progress updated to " + progress + "%"
        );
        return toDto(shipment);
    }

    @Transactional
    public ShipmentDto updateStatus(Long id, String status) {
        Shipment shipment = shipmentRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + id));
        Status prevStatus = shipment.getStatus();
        Status nextStatus = Status.valueOf(status.toUpperCase());
        shipment.setStatus(nextStatus);
        shipment = shipmentRepository.save(shipment);

        recordAudit(
                String.valueOf(shipment.getId()),
                nextStatus == Status.CANCELLED ? "CANCELLED" : "STATUS_CHANGED",
                Map.of("status", prevStatus.name()),
                Map.of("status", nextStatus.name()),
                "Shipment " + shipment.getShipmentCode() + " status changed from " + prevStatus + " to " + nextStatus
        );
        return toDto(shipment);
    }

    @Transactional
    public void delete(Long id) {
        if (!shipmentRepository.existsById(id)) {
            throw new ResourceNotFoundException("Shipment not found: " + id);
        }
        shipmentRepository.deleteById(id);
    }

    private void recordAudit(String entityId, String action, Object previousState, Object newState, String summary) {
        if (operationalAuditService != null) {
            operationalAuditService.record("SHIPMENT", entityId, action, previousState, newState, summary);
        }
    }

    private ShipmentDto toDto(Shipment shipment) {
        ShipmentDto dto = modelMapper.map(shipment, ShipmentDto.class);
        if (shipment.getVehicle() != null) {
            dto.setVehicleCode(shipment.getVehicle().getVehicleCode());
            dto.setDriverName(shipment.getVehicle().getDriverName());
        }
        return dto;
    }

    private PageResponse<ShipmentDto> mapPage(Page<Shipment> page) {
        List<ShipmentDto> content = page.getContent().stream()
                .map(this::toDto)
                .collect(Collectors.toList());
        return new PageResponse<>(content, page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages(), page.isLast());
    }
}
