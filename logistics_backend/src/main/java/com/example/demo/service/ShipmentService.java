package com.example.demo.service;

import com.example.demo.dto.PageResponse;
import com.example.demo.dto.ShipmentCreateRequest;
import com.example.demo.dto.ShipmentDto;
import com.example.demo.dto.ShipmentUpdateRequest;
import com.example.demo.entity.Order;
import com.example.demo.entity.Shipment;
import com.example.demo.entity.Shipment.Status;
import com.example.demo.entity.Vehicle;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.exception.StaleStateConflictException;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.security.SortAllowListValidator;
import jakarta.validation.Valid;
import java.util.LinkedHashMap;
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
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ShipmentService {

    public static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "shipmentCode", "origin", "destination", "status", "progress", "createdAt", "updatedAt"
    );

    private final ShipmentRepository shipmentRepository;
    private final VehicleRepository vehicleRepository;
    private final ModelMapper modelMapper;
    private OrderRepository orderRepository;
    private OrderService orderService;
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
    public void setOrderRepository(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @Autowired(required = false)
    public void setOrderService(OrderService orderService) {
        this.orderService = orderService;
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

    @Transactional(isolation = Isolation.READ_COMMITTED)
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
        if (request.getOrderId() != null && orderRepository != null) {
            Order order = orderRepository.findByIdForUpdate(request.getOrderId())
                    .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + request.getOrderId()));
            shipment.setOrder(order);
        }
        shipment = shipmentRepository.save(shipment);
        shipmentRepository.flush();

        recordOperation(
                String.valueOf(shipment.getId()),
                "SHIPMENT_CREATED",
                null,
                shipment.getVersion(),
                null,
                snapshot(shipment),
                "status: NONE -> " + shipment.getStatus().name() + ", progress: 0 -> 0",
                shipment.getShipmentCode(),
                "Shipment created: " + shipment.getShipmentCode() + " assigned to " + vehicle.getVehicleCode()
        );
        return toDto(shipment);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ShipmentDto update(Long id, @Valid ShipmentUpdateRequest request) {
        Shipment shipment = shipmentRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + id));
        assertExpectedVersion(shipment, request.getVersion());

        Long prevVersion = shipment.getVersion();
        Map<String, Object> prevState = snapshot(shipment);
        Integer prevProgress = shipment.getProgress();
        Status prevStatus = shipment.getStatus();

        if (request.getShipmentCode() != null && !request.getShipmentCode().isBlank()) {
            shipment.setShipmentCode(request.getShipmentCode().trim());
        }
        if (request.getOrigin() != null && !request.getOrigin().isBlank()) {
            shipment.setOrigin(request.getOrigin().trim());
        }
        if (request.getDestination() != null && !request.getDestination().isBlank()) {
            shipment.setDestination(request.getDestination().trim());
        }
        if (request.getVehicleCode() != null && !request.getVehicleCode().isBlank()) {
            Vehicle vehicle = vehicleRepository.findByVehicleCodeForUpdate(request.getVehicleCode())
                    .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found: " + request.getVehicleCode()));
            shipment.setVehicle(vehicle);
        }
        if (request.getSourceLat() != null) {
            shipment.setSourceLat(request.getSourceLat());
        }
        if (request.getSourceLng() != null) {
            shipment.setSourceLng(request.getSourceLng());
        }
        if (request.getDestLat() != null) {
            shipment.setDestLat(request.getDestLat());
        }
        if (request.getDestLng() != null) {
            shipment.setDestLng(request.getDestLng());
        }
        if (request.getProgress() != null) {
            shipment.setProgress(request.getProgress());
        }
        if (request.getStatus() != null && !request.getStatus().isBlank()) {
            Status nextStatus = Status.valueOf(request.getStatus().toUpperCase());
            shipment.setStatus(nextStatus);
        } else if (request.getProgress() != null) {
            if (request.getProgress() >= 100) {
                shipment.setStatus(Status.DELIVERED);
            } else if (request.getProgress() > 0 && shipment.getStatus() == Status.PENDING) {
                shipment.setStatus(Status.IN_TRANSIT);
            }
        }

        handleLinkedOrderStockLifecycle(shipment);
        shipment = shipmentRepository.save(shipment);
        shipmentRepository.flush();

        recordOperation(
                String.valueOf(shipment.getId()),
                "SHIPMENT_PROGRESS_UPDATED",
                prevVersion,
                shipment.getVersion(),
                prevState,
                snapshot(shipment),
                "status: " + prevStatus.name() + " -> " + shipment.getStatus().name()
                        + ", progress: " + prevProgress + "% -> " + shipment.getProgress() + "%",
                shipment.getShipmentCode(),
                "Shipment " + shipment.getShipmentCode() + " updated (status=" + shipment.getStatus()
                        + ", progress=" + shipment.getProgress() + "%)"
        );
        return toDto(shipment);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ShipmentDto updateProgress(Long id, Integer progress) {
        return updateProgress(id, progress, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ShipmentDto updateProgress(Long id, Integer progress, Long expectedVersion) {
        Shipment shipment = shipmentRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + id));
        assertExpectedVersion(shipment, expectedVersion);

        if (progress == null || progress < 0 || progress > 100) {
            throw new IllegalArgumentException("Progress must be between 0 and 100");
        }
        Long prevVersion = shipment.getVersion();
        Map<String, Object> prevState = snapshot(shipment);
        Integer prevProgress = shipment.getProgress();
        Status prevStatus = shipment.getStatus();

        shipment.setProgress(progress);
        if (progress >= 100) {
            shipment.setStatus(Status.DELIVERED);
        } else if (progress > 0) {
            shipment.setStatus(Status.IN_TRANSIT);
        }

        handleLinkedOrderStockLifecycle(shipment);
        shipment = shipmentRepository.save(shipment);
        shipmentRepository.flush();

        recordOperation(
                String.valueOf(shipment.getId()),
                "SHIPMENT_PROGRESS_UPDATED",
                prevVersion,
                shipment.getVersion(),
                prevState,
                snapshot(shipment),
                "progress: " + prevProgress + "% -> " + shipment.getProgress() + "%, status: "
                        + prevStatus.name() + " -> " + shipment.getStatus().name(),
                shipment.getShipmentCode(),
                "Shipment " + shipment.getShipmentCode() + " progress updated to " + progress + "%"
        );
        return toDto(shipment);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ShipmentDto updateStatus(Long id, String status) {
        return updateStatus(id, status, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ShipmentDto updateStatus(Long id, String status, Long expectedVersion) {
        Shipment shipment = shipmentRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + id));
        assertExpectedVersion(shipment, expectedVersion);

        Long prevVersion = shipment.getVersion();
        Map<String, Object> prevState = snapshot(shipment);
        Status prevStatus = shipment.getStatus();
        Status nextStatus = Status.valueOf(status.toUpperCase());
        shipment.setStatus(nextStatus);

        handleLinkedOrderStockLifecycle(shipment);
        shipment = shipmentRepository.save(shipment);
        shipmentRepository.flush();

        recordOperation(
                String.valueOf(shipment.getId()),
                "SHIPMENT_PROGRESS_UPDATED",
                prevVersion,
                shipment.getVersion(),
                prevState,
                snapshot(shipment),
                "status: " + prevStatus.name() + " -> " + nextStatus.name(),
                shipment.getShipmentCode(),
                "Shipment " + shipment.getShipmentCode() + " status changed from " + prevStatus + " to " + nextStatus
        );
        return toDto(shipment);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(Long id) {
        delete(id, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(Long id, Long expectedVersion) {
        Shipment shipment = shipmentRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + id));
        assertExpectedVersion(shipment, expectedVersion);

        Long prevVersion = shipment.getVersion();
        Map<String, Object> prevState = snapshot(shipment);
        String code = shipment.getShipmentCode();

        if (shipment.getOrder() != null && orderService != null && orderRepository != null) {
            Order lockedOrder = orderRepository.findByIdForUpdate(shipment.getOrder().getId()).orElse(null);
            if (lockedOrder != null) {
                orderService.releaseReservationForOrder(lockedOrder, code);
            }
        }

        shipmentRepository.delete(shipment);
        shipmentRepository.flush();

        recordOperation(
                String.valueOf(id),
                "SHIPMENT_DELETED",
                prevVersion,
                null,
                prevState,
                null,
                "deleted shipment " + code,
                code,
                "Shipment deleted: " + code
        );
    }

    private void handleLinkedOrderStockLifecycle(Shipment shipment) {
        if (shipment.getOrder() == null || orderService == null || orderRepository == null) {
            return;
        }
        Order lockedOrder = orderRepository.findByIdForUpdate(shipment.getOrder().getId()).orElse(null);
        if (lockedOrder == null) {
            return;
        }
        Status status = shipment.getStatus();
        if (status == Status.IN_TRANSIT || status == Status.DELIVERED) {
            orderService.commitReservationForOrder(lockedOrder, shipment.getShipmentCode());
        } else if (status == Status.CANCELLED) {
            orderService.releaseReservationForOrder(lockedOrder, shipment.getShipmentCode());
        }
    }

    private void assertExpectedVersion(Shipment shipment, Long expectedVersion) {
        if (expectedVersion != null && !expectedVersion.equals(shipment.getVersion())) {
            throw new StaleStateConflictException(
                    "Shipment " + shipment.getShipmentCode() + " was modified concurrently (expected v"
                            + expectedVersion + ", current v" + shipment.getVersion() + ")",
                    shipment.getVersion());
        }
    }

    private Map<String, Object> snapshot(Shipment shipment) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("shipmentCode", shipment.getShipmentCode());
        map.put("origin", shipment.getOrigin());
        map.put("destination", shipment.getDestination());
        map.put("status", shipment.getStatus() != null ? shipment.getStatus().name() : null);
        map.put("progress", shipment.getProgress());
        if (shipment.getVehicle() != null) {
            map.put("vehicleCode", shipment.getVehicle().getVehicleCode());
        }
        return map;
    }

    private void recordOperation(String entityId,
                                 String action,
                                 Long previousVersion,
                                 Long newVersion,
                                 Object previousState,
                                 Object newState,
                                 String deltaSummary,
                                 String referenceCode,
                                 String summary) {
        if (operationalAuditService != null) {
            operationalAuditService.recordOperation(
                    "SHIPMENT", entityId, action, previousVersion, newVersion,
                    previousState, newState, deltaSummary, referenceCode, summary);
        }
    }

    private ShipmentDto toDto(Shipment shipment) {
        ShipmentDto dto = modelMapper.map(shipment, ShipmentDto.class);
        if (dto.getVersion() == null) {
            dto.setVersion(shipment.getVersion());
        }
        if (shipment.getVehicle() != null) {
            dto.setVehicleCode(shipment.getVehicle().getVehicleCode());
            dto.setDriverName(shipment.getVehicle().getDriverName());
        }
        if (shipment.getOrder() != null) {
            dto.setOrderId(shipment.getOrder().getId());
            dto.setOrderReference(shipment.getOrder().getOrderReference());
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
