package com.example.demo.service;

import com.example.demo.dto.CustomerShipmentStatusRequest;
import com.example.demo.dto.PageResponse;
import com.example.demo.dto.ShipmentCreateRequest;
import com.example.demo.dto.ShipmentDto;
import com.example.demo.dto.ShipmentUpdateRequest;
import com.example.demo.entity.DeliveryPartner;
import com.example.demo.entity.Location;
import com.example.demo.entity.Order;
import com.example.demo.entity.Shipment;
import com.example.demo.entity.Shipment.Status;
import com.example.demo.entity.User;
import com.example.demo.entity.Vehicle;
import com.example.demo.exception.InvalidStateTransitionException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.exception.StaleStateConflictException;
import com.example.demo.repository.DeliveryPartnerRepository;
import com.example.demo.repository.LocationRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.security.AuditHmacService;
import com.example.demo.security.CustomUserDetails;
import com.example.demo.security.SortAllowListValidator;
import com.example.demo.security.TenantContext;
import com.example.demo.websocket.RedisWebSocketBridge;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.access.AccessDeniedException;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class ShipmentService {

    public static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "shipmentCode", "origin", "destination", "status", "progress", "createdAt", "updatedAt"
    );

    private static final Map<Status, Set<Status>> ALLOWED_SHIPMENT_TRANSITIONS;

    static {
        Map<Status, Set<Status>> map = new EnumMap<>(Status.class);
        map.put(Status.PENDING, EnumSet.of(Status.PENDING, Status.IN_TRANSIT, Status.DELIVERED, Status.CANCELLED));
        map.put(Status.IN_TRANSIT, EnumSet.of(
                Status.IN_TRANSIT, Status.OUT_FOR_DELIVERY, Status.DELAYED, Status.RTO_REQUESTED, Status.DELIVERED));
        map.put(Status.OUT_FOR_DELIVERY, EnumSet.of(
                Status.OUT_FOR_DELIVERY, Status.DELAYED, Status.IN_TRANSIT, Status.RTO_REQUESTED, Status.DELIVERED));
        map.put(Status.DELAYED, EnumSet.of(
                Status.DELAYED, Status.IN_TRANSIT, Status.OUT_FOR_DELIVERY, Status.RTO_REQUESTED, Status.DELIVERED));
        map.put(Status.RTO_REQUESTED, EnumSet.of(Status.RTO_REQUESTED, Status.RTO_COMPLETED));
        map.put(Status.RTO_COMPLETED, EnumSet.of(Status.RTO_COMPLETED));
        map.put(Status.DELIVERED, EnumSet.of(Status.DELIVERED));
        map.put(Status.CANCELLED, EnumSet.of(Status.CANCELLED));
        ALLOWED_SHIPMENT_TRANSITIONS = Map.copyOf(map);
    }

    private final ShipmentRepository shipmentRepository;
    private final VehicleRepository vehicleRepository;
    private final ModelMapper modelMapper;
    private OrderRepository orderRepository;
    private OrderService orderService;
    private OperationalAuditService operationalAuditService;
    private DeliveryPartnerRepository deliveryPartnerRepository;
    private LocationRepository locationRepository;
    private UserRepository userRepository;
    private RedisWebSocketBridge webSocketBridge;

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

    @Autowired(required = false)
    public void setDeliveryPartnerRepository(DeliveryPartnerRepository deliveryPartnerRepository) {
        this.deliveryPartnerRepository = deliveryPartnerRepository;
    }

    @Autowired(required = false)
    public void setLocationRepository(LocationRepository locationRepository) {
        this.locationRepository = locationRepository;
    }

    @Autowired(required = false)
    public void setUserRepository(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Autowired(required = false)
    public void setWebSocketBridge(RedisWebSocketBridge webSocketBridge) {
        this.webSocketBridge = webSocketBridge;
    }

    @Transactional(readOnly = true)
    public PageResponse<ShipmentDto> findAll(int page, int size, String sort, String dir) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        Sort sortObj = SortAllowListValidator.buildSort(sort, dir, ALLOWED_SORT_FIELDS, "createdAt");
        Pageable pageable = PageRequest.of(page, cappedSize, sortObj);
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Long customerOwnerId = resolveCustomerOwnerIdOrNull();
        Page<Shipment> shipments = customerOwnerId != null
                ? shipmentRepository.findByOrganizationIdAndOwnerUserId(orgId, customerOwnerId, pageable)
                : shipmentRepository.findByOrganizationId(orgId, pageable);
        return mapPage(shipments);
    }

    @Transactional(readOnly = true)
    public PageResponse<ShipmentDto> search(String keyword, int page, int size) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(page, cappedSize, Sort.by("createdAt").descending());
        String orgId = TenantContext.resolveCurrentOrganizationId();
        String escaped = AuditHmacService.escapeLikeWildcards(keyword);
        Long customerOwnerId = resolveCustomerOwnerIdOrNull();
        Page<Shipment> shipments = customerOwnerId != null
                ? shipmentRepository.searchByKeywordAndOrganizationIdAndOwnerUserId(
                        escaped, orgId, customerOwnerId, pageable)
                : shipmentRepository.searchByKeywordAndOrganizationId(escaped, orgId, pageable);
        return mapPage(shipments);
    }

    @Transactional(readOnly = true)
    public ShipmentDto findById(Long id) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Long customerOwnerId = resolveCustomerOwnerIdOrNull();
        Shipment shipment = (customerOwnerId != null
                ? shipmentRepository.findByIdAndOrganizationIdAndOwnerUserId(id, orgId, customerOwnerId)
                : shipmentRepository.findByIdAndOrganizationId(id, orgId))
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + id));
        return toDto(shipment);
    }

    @Transactional(readOnly = true)
    public PageResponse<ShipmentDto> findByStatus(String status, int page, int size) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        Status s = Status.valueOf(status.toUpperCase());
        Pageable pageable = PageRequest.of(page, cappedSize, Sort.by("createdAt").descending());
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Long customerOwnerId = resolveCustomerOwnerIdOrNull();
        Page<Shipment> shipments = customerOwnerId != null
                ? shipmentRepository.findByOrganizationIdAndOwnerUserIdAndStatus(orgId, customerOwnerId, s, pageable)
                : shipmentRepository.findByOrganizationIdAndStatus(orgId, s, pageable);
        return mapPage(shipments);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ShipmentDto create(@Valid ShipmentCreateRequest request) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        if (shipmentRepository.existsByShipmentCodeAndOrganizationId(request.getShipmentCode(), orgId)) {
            throw new IllegalArgumentException("Shipment code already exists: " + request.getShipmentCode());
        }
        Vehicle vehicle = null;
        if (request.getVehicleCode() != null && !request.getVehicleCode().isBlank()) {
            vehicle = vehicleRepository.findByVehicleCodeAndOrganizationIdForUpdate(
                            request.getVehicleCode().trim(), orgId)
                    .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found: " + request.getVehicleCode()));
        }
        Shipment shipment = new Shipment(request.getShipmentCode(), request.getOrigin(), request.getDestination());
        shipment.setOrganizationId(orgId);
        shipment.setVehicle(vehicle);
        shipment.setDeliveryPartner(resolveDeliveryPartner(
                request.getDeliveryPartnerId(), request.getDeliveryPartnerCode(), orgId));
        applyCoordinates(shipment, request.getSourceLat(), request.getSourceLng(),
                request.getDestLat(), request.getDestLng(), orgId);
        shipment.setStatus(Status.PENDING);
        shipment.setProgress(0);
        Order linkedOrder = null;
        if (request.getOrderId() != null && orderRepository != null) {
            linkedOrder = orderRepository.findByIdAndOrganizationIdForUpdate(request.getOrderId(), orgId)
                    .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + request.getOrderId()));
            if (linkedOrder.getStatus() == Order.Status.CANCELLED
                    || linkedOrder.getStatus() == Order.Status.DELIVERED
                    || linkedOrder.getStatus() == Order.Status.RTO_COMPLETED) {
                throw new InvalidStateTransitionException(
                        "Cannot create shipment for order in terminal status " + linkedOrder.getStatus().name(),
                        linkedOrder.getStatus().name(),
                        "SHIPMENT_LINKED");
            }
            shipment.setOrder(linkedOrder);
            shipment.setOwnerUserId(linkedOrder.getOwnerUserId());
            shipment.setStatus(Status.IN_TRANSIT);
            shipment.setProgress(15);
            if (vehicle != null && vehicleRepository != null) {
                vehicle.setStatus(Vehicle.Status.ON_ROUTE);
                vehicleRepository.saveAndFlush(vehicle);
            }
        } else {
            CustomUserDetails currentUser = TenantContext.resolveCurrentUser();
            if (currentUser != null) {
                shipment.setOwnerUserId(currentUser.getId());
            }
        }
        shipment = shipmentRepository.save(shipment);
        shipmentRepository.flush();
        if (linkedOrder != null && orderRepository != null) {
            if (orderService != null) {
                orderService.commitReservationForOrder(linkedOrder, shipment.getShipmentCode());
            }
            linkedOrder.setShipmentId(shipment.getId());
            linkedOrder.setStatus(Order.Status.IN_TRANSIT);
            orderRepository.save(linkedOrder);
            orderRepository.flush();
        }

        recordOperation(
                String.valueOf(shipment.getId()),
                "SHIPMENT_CREATED",
                null,
                shipment.getVersion(),
                null,
                snapshot(shipment),
                "status: NONE -> " + shipment.getStatus().name() + ", progress: " + shipment.getProgress() + "%",
                shipment.getShipmentCode(),
                "Shipment created: " + shipment.getShipmentCode()
                        + (vehicle != null ? " assigned to " + vehicle.getVehicleCode() : " (unassigned)")
        );
        ShipmentDto dto = toDto(shipment);
        publishShipmentBroadcast(shipment, linkedOrder, "SHIPMENT_CREATED");
        return dto;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ShipmentDto update(Long id, @Valid ShipmentUpdateRequest request) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Shipment shipment = shipmentRepository.findByIdAndOrganizationIdForUpdate(id, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + id));
        assertExpectedVersion(shipment, request.getVersion());

        Long prevVersion = shipment.getVersion();
        Map<String, Object> prevState = snapshot(shipment);
        Integer prevProgress = shipment.getProgress();
        Status prevStatus = shipment.getStatus();

        if (prevStatus == Status.DELIVERED || prevStatus == Status.CANCELLED || prevStatus == Status.RTO_COMPLETED) {
            throw new InvalidStateTransitionException(
                    "Cannot modify shipment in terminal status " + prevStatus.name(),
                    prevStatus.name(),
                    request.getStatus());
        }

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
            Vehicle vehicle = vehicleRepository.findByVehicleCodeAndOrganizationIdForUpdate(
                            request.getVehicleCode(), orgId)
                    .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found: " + request.getVehicleCode()));
            shipment.setVehicle(vehicle);
        }
        if (request.getDeliveryPartnerId() != null
                || (request.getDeliveryPartnerCode() != null && !request.getDeliveryPartnerCode().isBlank())) {
            shipment.setDeliveryPartner(resolveDeliveryPartner(
                    request.getDeliveryPartnerId(), request.getDeliveryPartnerCode(), orgId));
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

        Integer targetProgress = request.getProgress() != null ? request.getProgress() : shipment.getProgress();
        if (targetProgress == null) {
            targetProgress = 0;
        }
        if (targetProgress < 0 || targetProgress > 100) {
            throw new IllegalArgumentException("Progress must be between 0 and 100");
        }

        Status targetStatus;
        if (request.getStatus() != null && !request.getStatus().isBlank()) {
            targetStatus = Status.valueOf(request.getStatus().toUpperCase());
            assertValidShipmentTransition(prevStatus, targetStatus);
            if (targetStatus == Status.DELIVERED && request.getProgress() == null) {
                targetProgress = 100;
            }
            if (targetStatus == Status.DELIVERED && targetProgress != 100) {
                throw new InvalidStateTransitionException(
                        "DELIVERED shipment requires progress=100", prevStatus.name(), targetStatus.name());
            }
            if (targetStatus == Status.PENDING && targetProgress != 0) {
                throw new InvalidStateTransitionException(
                        "PENDING shipment requires progress=0", prevStatus.name(), targetStatus.name());
            }
        } else {
            targetStatus = prevStatus;
            if (request.getProgress() != null) {
                if (targetProgress >= 100) {
                    targetStatus = Status.DELIVERED;
                } else if (targetProgress > 0 && prevStatus == Status.PENDING) {
                    targetStatus = Status.IN_TRANSIT;
                }
            }
        }
        shipment.setProgress(targetProgress);
        shipment.setStatus(targetStatus);

        Order linkedOrder = handleLinkedOrderStockLifecycle(shipment);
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
        publishShipmentBroadcast(shipment, linkedOrder, "SHIPMENT_UPDATED");
        return toDto(shipment);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ShipmentDto updateProgress(Long id, Integer progress) {
        return updateProgress(id, progress, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ShipmentDto updateProgress(Long id, Integer progress, Long expectedVersion) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Shipment shipment = shipmentRepository.findByIdAndOrganizationIdForUpdate(id, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + id));
        assertExpectedVersion(shipment, expectedVersion);

        if (progress == null || progress < 0 || progress > 100) {
            throw new IllegalArgumentException("Progress must be between 0 and 100");
        }
        Long prevVersion = shipment.getVersion();
        Map<String, Object> prevState = snapshot(shipment);
        Integer prevProgress = shipment.getProgress();
        Status prevStatus = shipment.getStatus();
        if (prevStatus == Status.DELIVERED || prevStatus == Status.CANCELLED || prevStatus == Status.RTO_COMPLETED) {
            throw new InvalidStateTransitionException(
                    "Cannot update progress for shipment in terminal status " + prevStatus.name(),
                    prevStatus.name(),
                    prevStatus.name());
        }

        Status nextStatus = prevStatus;
        if (progress >= 100) {
            nextStatus = Status.DELIVERED;
        } else if (progress > 0) {
            nextStatus = Status.IN_TRANSIT;
        }
        assertValidShipmentTransition(prevStatus, nextStatus);
        shipment.setProgress(progress);
        shipment.setStatus(nextStatus);

        Order linkedOrder = handleLinkedOrderStockLifecycle(shipment);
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
        publishShipmentBroadcast(shipment, linkedOrder, "SHIPMENT_PROGRESS_UPDATED");
        return toDto(shipment);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ShipmentDto updateStatus(Long id, String status) {
        return updateStatus(id, status, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ShipmentDto updateStatus(Long id, String status, Long expectedVersion) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Shipment shipment = shipmentRepository.findByIdAndOrganizationIdForUpdate(id, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + id));
        assertExpectedVersion(shipment, expectedVersion);

        Long prevVersion = shipment.getVersion();
        Map<String, Object> prevState = snapshot(shipment);
        Status prevStatus = shipment.getStatus();
        Status nextStatus = Status.valueOf(status.toUpperCase(Locale.ROOT));
        assertValidShipmentTransition(prevStatus, nextStatus);
        shipment.setStatus(nextStatus);
        if (nextStatus == Status.DELIVERED) {
            shipment.setProgress(100);
        } else if (nextStatus == Status.PENDING) {
            shipment.setProgress(0);
        } else if (nextStatus == Status.RTO_REQUESTED && shipment.getRtoRequestedAt() == null) {
            shipment.setRtoRequestedAt(Instant.now());
        } else if (nextStatus == Status.RTO_COMPLETED) {
            shipment.setRtoCompletedAt(Instant.now());
        }

        Order linkedOrder = handleLinkedOrderStockLifecycle(shipment);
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
        publishShipmentBroadcast(shipment, linkedOrder, "SHIPMENT_STATUS_UPDATED");
        return toDto(shipment);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(Long id) {
        delete(id, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(Long id, Long expectedVersion) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Shipment shipment = shipmentRepository.findByIdAndOrganizationIdForUpdate(id, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + id));
        assertExpectedVersion(shipment, expectedVersion);
        if (shipment.getStatus() == Status.DELIVERED
                || shipment.getStatus() == Status.IN_TRANSIT
                || shipment.getStatus() == Status.OUT_FOR_DELIVERY
                || shipment.getStatus() == Status.DELAYED
                || shipment.getStatus() == Status.RTO_REQUESTED) {
            throw new InvalidStateTransitionException(
                    "Cannot delete shipment in status " + shipment.getStatus().name(),
                    shipment.getStatus().name(),
                    "DELETED");
        }

        Long prevVersion = shipment.getVersion();
        Map<String, Object> prevState = snapshot(shipment);
        String code = shipment.getShipmentCode();

        if (shipment.getOrder() != null && orderService != null && orderRepository != null) {
            Order lockedOrder = orderRepository.findByIdAndOrganizationIdForUpdate(
                    shipment.getOrder().getId(), orgId).orElse(null);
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

    private void assertValidShipmentTransition(Status previous, Status next) {
        Set<Status> allowed = ALLOWED_SHIPMENT_TRANSITIONS.getOrDefault(previous, Set.of());
        if (!allowed.contains(next)) {
            throw new InvalidStateTransitionException(
                    "Invalid shipment state transition from " + previous + " to " + next,
                    previous.name(),
                    next.name());
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ShipmentDto updateCustomerShipmentStatus(Long id, CustomerShipmentStatusRequest request) {
        CustomUserDetails currentUser = TenantContext.resolveCurrentUser();
        Long ownerId = currentUser != null ? currentUser.getId() : null;
        if (ownerId == null) {
            throw new AccessDeniedException("Authenticated customer required");
        }
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Shipment shipment = shipmentRepository.findByIdAndOrganizationIdAndOwnerUserIdForUpdate(id, orgId, ownerId)
                .or(() -> !TenantContext.DEFAULT_ORGANIZATION_ID.equals(orgId)
                        ? shipmentRepository.findByIdAndOrganizationIdAndOwnerUserIdForUpdate(
                                id, TenantContext.DEFAULT_ORGANIZATION_ID, ownerId)
                        : java.util.Optional.empty())
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + id));
        assertExpectedVersion(shipment, request.getVersion());

        String requestedRaw = request.getStatus() != null ? request.getStatus().trim().toUpperCase(Locale.ROOT) : "";
        if (!"CANCELLED".equals(requestedRaw) && !"DELIVERED".equals(requestedRaw)) {
            throw new AccessDeniedException(
                    "Customers are only permitted to set shipment status to CANCELLED or DELIVERED (rejected: "
                            + requestedRaw + ")");
        }

        Status prevStatus = shipment.getStatus();
        Integer prevProgress = shipment.getProgress();
        Long prevVersion = shipment.getVersion();
        Map<String, Object> prevState = snapshot(shipment);

        if (prevStatus == Status.DELIVERED || prevStatus == Status.CANCELLED || prevStatus == Status.RTO_COMPLETED) {
            throw new InvalidStateTransitionException(
                    "Cannot transition shipment from terminal status " + prevStatus.name(),
                    prevStatus.name(),
                    requestedRaw);
        }

        Order linkedOrder = null;
        String shipOrg = TenantContext.normalizeOrganizationId(shipment.getOrganizationId());
        if (shipment.getOrder() != null && orderRepository != null) {
            linkedOrder = orderRepository.findByIdAndOrganizationIdForUpdate(shipment.getOrder().getId(), shipOrg)
                    .orElse(null);
        }

        if ("CANCELLED".equals(requestedRaw)) {
            String reason = request.getReason() != null ? request.getReason().trim() : "";
            if (reason.length() < 10 || reason.length() > 500) {
                throw new IllegalArgumentException(
                        "Cancellation reason must be between 10 and 500 characters");
            }
            if (!isItemConfirmed(request.getItemConfirmation())) {
                throw new IllegalArgumentException(
                        "Item confirmation is required to cancel a shipment");
            }

            shipment.setStatus(Status.CANCELLED);
            shipment = shipmentRepository.saveAndFlush(shipment);
            releaseVehicleIfAssigned(shipment);

            if (linkedOrder != null) {
                if (orderService != null) {
                    orderService.restoreOrReleaseStockForOrder(linkedOrder, shipment.getShipmentCode());
                }
                linkedOrder.setStatus(Order.Status.CANCELLED);
                linkedOrder.setCancellationReason(reason);
                linkedOrder.setCancelledByRole("CUSTOMER");
                linkedOrder.setCancelledAt(Instant.now());
                orderRepository.saveAndFlush(linkedOrder);
            }

            recordOperation(
                    String.valueOf(shipment.getId()),
                    "CUSTOMER_SHIPMENT_CANCELLED",
                    prevVersion,
                    shipment.getVersion(),
                    prevState,
                    snapshot(shipment),
                    "status: " + prevStatus.name() + " -> CANCELLED (CUSTOMER)",
                    shipment.getShipmentCode(),
                    "Customer cancelled shipment " + shipment.getShipmentCode() + ": " + reason
            );
            publishShipmentBroadcast(shipment, linkedOrder, "ORDER_CANCELLED");
            return toDto(shipment);
        }

        shipment.setStatus(Status.DELIVERED);
        shipment.setProgress(100);
        shipment = shipmentRepository.saveAndFlush(shipment);
        releaseVehicleIfAssigned(shipment);

        if (linkedOrder != null) {
            if (orderService != null) {
                orderService.commitReservationForOrder(linkedOrder, shipment.getShipmentCode());
            }
            linkedOrder.setStatus(Order.Status.DELIVERED);
            orderRepository.saveAndFlush(linkedOrder);
        }

        recordOperation(
                String.valueOf(shipment.getId()),
                "CUSTOMER_DELIVERY_CONFIRMED",
                prevVersion,
                shipment.getVersion(),
                prevState,
                snapshot(shipment),
                "progress: " + prevProgress + "% -> 100%, status: " + prevStatus.name() + " -> DELIVERED",
                shipment.getShipmentCode(),
                "Customer confirmed delivery for shipment " + shipment.getShipmentCode()
        );
        publishShipmentBroadcast(shipment, linkedOrder, "ORDER_DELIVERY_CONFIRMED");
        return toDto(shipment);
    }

    private boolean isItemConfirmed(Object confirmation) {
        if (confirmation instanceof Boolean b) {
            return b;
        }
        if (confirmation instanceof String s) {
            String trimmed = s.trim();
            return !trimmed.isEmpty() && !"false".equalsIgnoreCase(trimmed);
        }
        return false;
    }

    private void releaseVehicleIfAssigned(Shipment shipment) {
        if (shipment != null && shipment.getVehicle() != null && vehicleRepository != null) {
            Vehicle vehicle = shipment.getVehicle();
            vehicle.setStatus(Vehicle.Status.AVAILABLE);
            vehicleRepository.saveAndFlush(vehicle);
        }
    }

    private void publishShipmentBroadcast(Shipment shipment, Order linkedOrder, String eventType) {
        if (webSocketBridge == null || shipment == null) {
            return;
        }
        String orgId = TenantContext.normalizeOrganizationId(shipment.getOrganizationId());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", eventType);
        payload.put("shipmentId", shipment.getId());
        payload.put("shipmentCode", shipment.getShipmentCode());
        payload.put("status", shipment.getStatus() != null ? shipment.getStatus().name() : null);
        payload.put("progress", shipment.getProgress());
        payload.put("orderId", linkedOrder != null ? linkedOrder.getId()
                : (shipment.getOrder() != null ? shipment.getOrder().getId() : null));
        payload.put("organizationId", orgId);
        payload.put("timestamp", Instant.now().toString());

        Map<String, Object> orderPayload = null;
        if (linkedOrder != null) {
            orderPayload = new LinkedHashMap<>(payload);
            orderPayload.put("orderReference", linkedOrder.getOrderReference());
            orderPayload.put("orderStatus", linkedOrder.getStatus() != null ? linkedOrder.getStatus().name() : null);
        }

        Long targetUserId = shipment.getOwnerUserId() != null
                ? shipment.getOwnerUserId()
                : (linkedOrder != null ? linkedOrder.getOwnerUserId() : null);
        String ownerEmail = null;
        if (targetUserId != null && userRepository != null) {
            ownerEmail = userRepository.findById(targetUserId)
                    .map(User::getEmail)
                    .filter(email -> email != null && !email.isBlank())
                    .orElse(null);
        }

        final Long shipmentId = shipment.getId();
        final Map<String, Object> finalOrderPayload = orderPayload;
        final String finalOwnerEmail = ownerEmail;
        Runnable emit = () -> {
            webSocketBridge.broadcastToOrganization(orgId, "/topic/org/" + orgId + "/shipments", payload);
            if (shipmentId != null) {
                webSocketBridge.broadcastToOrganization(
                        orgId, "/topic/org/" + orgId + "/shipments/" + shipmentId, payload);
            }
            if (finalOrderPayload != null) {
                webSocketBridge.broadcastToOrganization(orgId, "/topic/org/" + orgId + "/orders", finalOrderPayload);
            }
            if (finalOwnerEmail != null) {
                webSocketBridge.sendToUser(finalOwnerEmail, "/queue/orders", payload);
            }
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    emit.run();
                }
            });
        } else {
            emit.run();
        }
    }

    private Order handleLinkedOrderStockLifecycle(Shipment shipment) {
        Status status = shipment.getStatus();
        if (status == Status.DELIVERED || status == Status.CANCELLED || status == Status.RTO_COMPLETED) {
            releaseVehicleIfAssigned(shipment);
        } else if ((status == Status.IN_TRANSIT || status == Status.OUT_FOR_DELIVERY || status == Status.DELAYED)
                && shipment.getVehicle() != null && vehicleRepository != null) {
            Vehicle vehicle = shipment.getVehicle();
            if (vehicle.getStatus() == Vehicle.Status.AVAILABLE) {
                vehicle.setStatus(Vehicle.Status.ON_ROUTE);
                vehicleRepository.saveAndFlush(vehicle);
            }
        }
        if (shipment.getOrder() == null || orderService == null || orderRepository == null) {
            return null;
        }
        String orgId = TenantContext.normalizeOrganizationId(shipment.getOrganizationId());
        Order lockedOrder = orderRepository.findByIdAndOrganizationIdForUpdate(
                shipment.getOrder().getId(), orgId).orElse(null);
        if (lockedOrder == null) {
            return null;
        }
        if (status == Status.IN_TRANSIT || status == Status.OUT_FOR_DELIVERY
                || status == Status.DELAYED || status == Status.DELIVERED) {
            orderService.commitReservationForOrder(lockedOrder, shipment.getShipmentCode());
            Order.Status targetOrderStatus = Order.Status.valueOf(status.name());
            if (lockedOrder.getStatus() != targetOrderStatus
                    && lockedOrder.getStatus() != Order.Status.DELIVERED
                    && lockedOrder.getStatus() != Order.Status.CANCELLED
                    && lockedOrder.getStatus() != Order.Status.RTO_COMPLETED) {
                lockedOrder.setStatus(targetOrderStatus);
                lockedOrder = orderRepository.save(lockedOrder);
            }
        } else if (status == Status.RTO_REQUESTED) {
            if (lockedOrder.getStatus() != Order.Status.RTO_REQUESTED
                    && lockedOrder.getStatus() != Order.Status.RTO_COMPLETED
                    && lockedOrder.getStatus() != Order.Status.DELIVERED
                    && lockedOrder.getStatus() != Order.Status.CANCELLED) {
                lockedOrder.setStatus(Order.Status.RTO_REQUESTED);
                if (lockedOrder.getRtoRequestedAt() == null) {
                    lockedOrder.setRtoRequestedAt(Instant.now());
                }
                lockedOrder = orderRepository.save(lockedOrder);
            }
        } else if (status == Status.RTO_COMPLETED) {
            if (lockedOrder.getStatus() != Order.Status.RTO_COMPLETED) {
                lockedOrder.setStatus(Order.Status.RTO_COMPLETED);
                if (lockedOrder.getRtoCompletedAt() == null) {
                    lockedOrder.setRtoCompletedAt(Instant.now());
                }
                lockedOrder = orderRepository.save(lockedOrder);
            }
            orderService.restoreOrReleaseStockForOrder(lockedOrder, shipment.getShipmentCode());
        } else if (status == Status.CANCELLED) {
            orderService.restoreOrReleaseStockForOrder(lockedOrder, shipment.getShipmentCode());
            if (lockedOrder.getStatus() != Order.Status.DELIVERED
                    && lockedOrder.getStatus() != Order.Status.CANCELLED
                    && lockedOrder.getStatus() != Order.Status.RTO_COMPLETED) {
                lockedOrder.setStatus(Order.Status.CANCELLED);
                if (lockedOrder.getCancellationReason() == null) {
                    lockedOrder.setCancellationReason("Linked shipment " + shipment.getShipmentCode() + " was cancelled");
                }
                lockedOrder.setCancelledAt(java.time.Instant.now());
                lockedOrder.setCancelledByRole("OPERATOR");
                lockedOrder = orderRepository.save(lockedOrder);
            }
        }
        return lockedOrder;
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

    // ==================== POD & RTO completion ====================

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ShipmentDto completePod(Long shipmentId, String podNotes) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Shipment shipment = shipmentRepository.findByIdAndOrganizationIdForUpdate(shipmentId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + shipmentId));

        if (shipment.getStatus() == Shipment.Status.PENDING
                || shipment.getStatus() == Shipment.Status.CANCELLED
                || shipment.getStatus() == Shipment.Status.RTO_REQUESTED
                || shipment.getStatus() == Shipment.Status.RTO_COMPLETED) {
            throw new InvalidStateTransitionException(
                    "Cannot complete POD for shipment in status " + shipment.getStatus().name(),
                    shipment.getStatus().name(),
                    Shipment.Status.DELIVERED.name());
        }

        Long prevVersion = shipment.getVersion();
        Map<String, Object> prevState = snapshot(shipment);
        Status prevStatus = shipment.getStatus();

        shipment.setStatus(Status.DELIVERED);
        shipment.setProgress(100);
        shipment.setPodNotes(podNotes != null ? podNotes.trim() : null);
        shipment.setDeliveredByRole("OPERATOR");
        shipment = shipmentRepository.saveAndFlush(shipment);

        releaseVehicleIfAssigned(shipment);

        Order linkedOrder = shipment.getOrder();
        if (linkedOrder != null && orderService != null && orderRepository != null) {
            String shipOrg = TenantContext.normalizeOrganizationId(shipment.getOrganizationId());
            linkedOrder = orderRepository.findByIdAndOrganizationIdForUpdate(linkedOrder.getId(), shipOrg)
                    .orElse(linkedOrder);
            orderService.commitReservationForOrder(linkedOrder, shipment.getShipmentCode());
            linkedOrder.setStatus(Order.Status.DELIVERED);
            linkedOrder = orderRepository.saveAndFlush(linkedOrder);
        }

        recordOperation(
                String.valueOf(shipment.getId()),
                "SHIPMENT_POD_COMPLETED",
                prevVersion,
                shipment.getVersion(),
                prevState,
                snapshot(shipment),
                "status: " + prevStatus.name() + " -> DELIVERED (POD completed)",
                shipment.getShipmentCode(),
                "POD completed for shipment " + shipment.getShipmentCode() + " by OPERATOR"
        );
        publishShipmentBroadcast(shipment, linkedOrder, "SHIPMENT_POD_COMPLETED");
        return toDto(shipment);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ShipmentDto completeRto(Long shipmentId) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Shipment shipment = shipmentRepository.findByIdAndOrganizationIdForUpdate(shipmentId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + shipmentId));

        if (shipment.getStatus() != Shipment.Status.RTO_REQUESTED) {
            throw new InvalidStateTransitionException(
                    "Cannot complete RTO for shipment in status " + shipment.getStatus().name(),
                    shipment.getStatus().name(),
                    Shipment.Status.RTO_COMPLETED.name());
        }

        Long prevVersion = shipment.getVersion();
        Map<String, Object> prevState = snapshot(shipment);
        Status prevStatus = shipment.getStatus();

        shipment.setStatus(Status.RTO_COMPLETED);
        shipment.setRtoCompletedAt(Instant.now());
        shipment = shipmentRepository.saveAndFlush(shipment);

        releaseVehicleIfAssigned(shipment);

        Order linkedOrder = shipment.getOrder();
        if (linkedOrder != null && orderService != null && orderRepository != null) {
            String shipOrg = TenantContext.normalizeOrganizationId(shipment.getOrganizationId());
            Long linkedOrderId = linkedOrder.getId();
            linkedOrder = orderRepository.findByIdAndOrganizationIdForUpdate(linkedOrderId, shipOrg)
                    .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + linkedOrderId));
            linkedOrder.setStatus(Order.Status.RTO_COMPLETED);
            linkedOrder.setRtoCompletedAt(Instant.now());
            linkedOrder = orderRepository.saveAndFlush(linkedOrder);

            orderService.restoreOrReleaseStockForOrder(linkedOrder, linkedOrder.getOrderReference());
        }

        recordOperation(
                String.valueOf(shipment.getId()),
                "SHIPMENT_RTO_COMPLETED",
                prevVersion,
                shipment.getVersion(),
                prevState,
                snapshot(shipment),
                "status: " + prevStatus.name() + " -> RTO_COMPLETED",
                shipment.getShipmentCode(),
                "RTO completed for shipment " + shipment.getShipmentCode()
        );
        publishShipmentBroadcast(shipment, linkedOrder, "SHIPMENT_RTO_COMPLETED");
        return toDto(shipment);
    }

    private Order lockedOrderById(Long orderId, String orgId) {
        if (orderRepository == null) {
            return null;
        }
        return orderRepository.findByIdAndOrganizationId(orderId, orgId).orElse(null);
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

    private Long resolveCustomerOwnerIdOrNull() {
        CustomUserDetails currentUser = TenantContext.resolveCurrentUser();
        if (currentUser != null && currentUser.getUser() != null
                && currentUser.getUser().getRole() == User.Role.CUSTOMER) {
            return currentUser.getId() != null ? currentUser.getId() : -1L;
        }
        return null;
    }

    private PageResponse<ShipmentDto> mapPage(Page<Shipment> page) {
        List<ShipmentDto> content = page.getContent().stream()
                .map(this::toDto)
                .collect(Collectors.toList());
        return new PageResponse<>(content, page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages(), page.isLast());
    }

    private DeliveryPartner resolveDeliveryPartner(Long partnerId, String partnerCode, String orgId) {
        if (deliveryPartnerRepository == null) {
            return null;
        }
        if (partnerId != null) {
            return deliveryPartnerRepository.findByIdAndOrganizationId(partnerId, orgId)
                    .orElseThrow(() -> new ResourceNotFoundException("Delivery partner not found: " + partnerId));
        }
        if (partnerCode != null && !partnerCode.isBlank()) {
            return deliveryPartnerRepository.findByPartnerCodeAndOrganizationId(
                    partnerCode.trim().toUpperCase(Locale.ROOT), orgId)
                    .orElseThrow(() -> new ResourceNotFoundException("Delivery partner not found: " + partnerCode));
        }
        return null;
    }

    private void applyCoordinates(Shipment shipment,
                                  Double sourceLat, Double sourceLng,
                                  Double destLat, Double destLng,
                                  String orgId) {
        Double sLat = sourceLat;
        Double sLng = sourceLng;
        Double dLat = destLat;
        Double dLng = destLng;
        if (locationRepository != null) {
            if ((sLat == null || sLng == null) && shipment.getOrigin() != null) {
                Location originLoc = locationRepository.findByCityIgnoreCaseAndOrganizationId(
                        shipment.getOrigin().trim(), orgId).orElse(null);
                if (originLoc != null) {
                    sLat = originLoc.getLatitude();
                    sLng = originLoc.getLongitude();
                }
            }
            if ((dLat == null || dLng == null) && shipment.getDestination() != null) {
                Location destLoc = locationRepository.findByCityIgnoreCaseAndOrganizationId(
                        shipment.getDestination().trim(), orgId).orElse(null);
                if (destLoc != null) {
                    dLat = destLoc.getLatitude();
                    dLng = destLoc.getLongitude();
                }
            }
        }
        if (sLat != null) shipment.setSourceLat(sLat);
        if (sLng != null) shipment.setSourceLng(sLng);
        if (dLat != null) shipment.setDestLat(dLat);
        if (dLng != null) shipment.setDestLng(dLng);
    }

    private ShipmentDto toDto(Shipment shipment) {
        ShipmentDto dto = modelMapper.map(shipment, ShipmentDto.class);
        if (dto.getVersion() == null) {
            dto.setVersion(shipment.getVersion());
        }
        boolean isCustomer = resolveCustomerOwnerIdOrNull() != null;
        if (shipment.getVehicle() != null && !isCustomer) {
            dto.setVehicleCode(shipment.getVehicle().getVehicleCode());
            dto.setDriverName(shipment.getVehicle().getDriverName());
        } else if (isCustomer) {
            dto.setVehicleCode(null);
            dto.setDriverName(null);
        }
        if (shipment.getOrder() != null) {
            dto.setOrderId(shipment.getOrder().getId());
            dto.setOrderReference(shipment.getOrder().getOrderReference());
        }
        if (shipment.getDeliveryPartner() != null) {
            dto.setDeliveryPartnerId(shipment.getDeliveryPartner().getId());
            dto.setDeliveryPartnerCode(shipment.getDeliveryPartner().getPartnerCode());
            dto.setDeliveryPartnerName(shipment.getDeliveryPartner().getName());
        }
        dto.setRtoReason(shipment.getRtoReason());
        dto.setRtoRequestedAt(shipment.getRtoRequestedAt());
        dto.setRtoCompletedAt(shipment.getRtoCompletedAt());
        dto.setPodNotes(shipment.getPodNotes());
        dto.setDeliveredByRole(shipment.getDeliveredByRole());
        return dto;
    }
}
