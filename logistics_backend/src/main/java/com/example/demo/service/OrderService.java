package com.example.demo.service;

import com.example.demo.dto.CustomerCatalogItemDto;
import com.example.demo.dto.CustomerOrderRequest;
import com.example.demo.dto.LocationDto;
import com.example.demo.dto.OrderCancelRequest;
import com.example.demo.dto.OrderCreateRequest;
import com.example.demo.dto.OrderDispatchRequest;
import com.example.demo.dto.OrderDto;
import com.example.demo.dto.OrderItemDto;
import com.example.demo.dto.OrderItemRequest;
import com.example.demo.dto.OrderRadialTelemetryResponse;
import com.example.demo.dto.OrderStatusUpdateRequest;
import com.example.demo.dto.PageResponse;
import com.example.demo.dto.ShipmentDto;
import com.example.demo.entity.DeliveryPartner;
import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.Location;
import com.example.demo.entity.Order;
import com.example.demo.entity.Order.ReservationState;
import com.example.demo.entity.Order.Status;
import com.example.demo.entity.OrderItem;
import com.example.demo.entity.Shipment;
import com.example.demo.entity.Vehicle;
import com.example.demo.exception.InvalidStateTransitionException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.exception.StaleStateConflictException;
import com.example.demo.repository.DeliveryPartnerRepository;
import com.example.demo.repository.InventoryItemRepository;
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
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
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
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class OrderService {

    public static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "orderReference", "customer", "status", "dispatchDate", "createdAt", "updatedAt"
    );

    private static final Map<Status, Set<Status>> ALLOWED_ORDER_TRANSITIONS;

    static {
        Map<Status, Set<Status>> map = new EnumMap<>(Status.class);
        map.put(Status.PENDING, EnumSet.of(Status.PENDING, Status.CONFIRMED, Status.IN_TRANSIT, Status.DELIVERED, Status.CANCELLED));
        map.put(Status.CONFIRMED, EnumSet.of(Status.CONFIRMED, Status.IN_TRANSIT, Status.OUT_FOR_DELIVERY, Status.DELAYED, Status.CANCELLED));
        map.put(Status.IN_TRANSIT, EnumSet.of(Status.IN_TRANSIT, Status.OUT_FOR_DELIVERY, Status.DELAYED, Status.RTO_REQUESTED, Status.DELIVERED));
        map.put(Status.OUT_FOR_DELIVERY, EnumSet.of(Status.OUT_FOR_DELIVERY, Status.DELAYED, Status.IN_TRANSIT, Status.RTO_REQUESTED, Status.DELIVERED));
        map.put(Status.DELAYED, EnumSet.of(Status.DELAYED, Status.IN_TRANSIT, Status.OUT_FOR_DELIVERY, Status.RTO_REQUESTED, Status.DELIVERED));
        map.put(Status.RTO_REQUESTED, EnumSet.of(Status.RTO_REQUESTED, Status.RTO_COMPLETED));
        map.put(Status.RTO_COMPLETED, EnumSet.of(Status.RTO_COMPLETED));
        map.put(Status.DELIVERED, EnumSet.of(Status.DELIVERED));
        map.put(Status.CANCELLED, EnumSet.of(Status.CANCELLED));
        ALLOWED_ORDER_TRANSITIONS = Map.copyOf(map);
    }

    private final OrderRepository orderRepository;
    private final ModelMapper modelMapper;
    private InventoryService inventoryService;
    private OperationalAuditService operationalAuditService;
    private InventoryItemRepository inventoryItemRepository;
    private LocationRepository locationRepository;
    private VehicleRepository vehicleRepository;
    private DeliveryPartnerRepository deliveryPartnerRepository;
    private ShipmentRepository shipmentRepository;
    private UserRepository userRepository;
    private RedisWebSocketBridge webSocketBridge;

    @Autowired
    public OrderService(OrderRepository orderRepository, ModelMapper modelMapper) {
        this.orderRepository = orderRepository;
        this.modelMapper = modelMapper;
    }

    @Autowired(required = false)
    public void setInventoryService(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @Autowired(required = false)
    public void setOperationalAuditService(OperationalAuditService operationalAuditService) {
        this.operationalAuditService = operationalAuditService;
    }

    @Autowired(required = false)
    public void setInventoryItemRepository(InventoryItemRepository inventoryItemRepository) {
        this.inventoryItemRepository = inventoryItemRepository;
    }

    @Autowired(required = false)
    public void setLocationRepository(LocationRepository locationRepository) {
        this.locationRepository = locationRepository;
    }

    @Autowired(required = false)
    public void setVehicleRepository(VehicleRepository vehicleRepository) {
        this.vehicleRepository = vehicleRepository;
    }

    @Autowired(required = false)
    public void setDeliveryPartnerRepository(DeliveryPartnerRepository deliveryPartnerRepository) {
        this.deliveryPartnerRepository = deliveryPartnerRepository;
    }

    @Autowired(required = false)
    public void setShipmentRepository(ShipmentRepository shipmentRepository) {
        this.shipmentRepository = shipmentRepository;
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
    public PageResponse<OrderDto> findAll(int page, int size, String sort, String dir) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        Sort sortObj = SortAllowListValidator.buildSort(sort, dir, ALLOWED_SORT_FIELDS, "createdAt");
        Pageable pageable = PageRequest.of(page, cappedSize, sortObj);
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Long customerOwnerId = resolveCustomerOwnerIdOrNull();
        Page<Order> orders = customerOwnerId != null
                ? orderRepository.findByOrganizationIdAndOwnerUserId(orgId, customerOwnerId, pageable)
                : orderRepository.findByOrganizationId(orgId, pageable);
        return mapPage(orders);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderDto> search(String keyword, int page, int size) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(page, cappedSize, Sort.by("createdAt").descending());
        String orgId = TenantContext.resolveCurrentOrganizationId();
        String escaped = AuditHmacService.escapeLikeWildcards(keyword);
        Long customerOwnerId = resolveCustomerOwnerIdOrNull();
        Page<Order> orders = customerOwnerId != null
                ? orderRepository.searchByKeywordAndOrganizationIdAndOwnerUserId(
                        escaped, orgId, customerOwnerId, pageable)
                : orderRepository.searchByKeywordAndOrganizationId(escaped, orgId, pageable);
        return mapPage(orders);
    }

    @Transactional(readOnly = true)
    public OrderDto findById(Long id) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Long customerOwnerId = resolveCustomerOwnerIdOrNull();
        Order order = (customerOwnerId != null
                ? orderRepository.findByIdAndOrganizationIdAndOwnerUserId(id, orgId, customerOwnerId)
                : orderRepository.findByIdAndOrganizationId(id, orgId))
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + id));
        OrderDto dto = toDto(order);
        publishOrderBroadcast(order, dto, null, "ORDER_STATUS_UPDATED");
        return dto;
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderDto> findByStatus(String status, int page, int size) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        Status s = Status.valueOf(status.toUpperCase());
        Pageable pageable = PageRequest.of(page, cappedSize, Sort.by("createdAt").descending());
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Long customerOwnerId = resolveCustomerOwnerIdOrNull();
        Page<Order> orders = customerOwnerId != null
                ? orderRepository.findByOrganizationIdAndOwnerUserIdAndStatus(orgId, customerOwnerId, s, pageable)
                : orderRepository.findByOrganizationIdAndStatus(orgId, s, pageable);
        return mapPage(orders);
    }

    private Long resolveCustomerOwnerIdOrNull() {
        CustomUserDetails currentUser = TenantContext.resolveCurrentUser();
        if (currentUser != null && currentUser.getUser() != null
                && currentUser.getUser().getRole() == com.example.demo.entity.User.Role.CUSTOMER) {
            return currentUser.getId() != null ? currentUser.getId() : -1L;
        }
        return null;
    }

    @Transactional(readOnly = true)
    public List<CustomerCatalogItemDto> getCustomerCatalog() {
        if (inventoryItemRepository == null) {
            return List.of();
        }
        String orgId = TenantContext.resolveCurrentOrganizationId();
        return inventoryItemRepository.findByOrganizationId(orgId).stream()
                .sorted(Comparator.comparing(InventoryItem::getName, String.CASE_INSENSITIVE_ORDER))
                .map(item -> {
                    int avail = item.getAvailableQuantity() != null ? item.getAvailableQuantity() : 0;
                    CustomerCatalogItemDto dto = new CustomerCatalogItemDto();
                    dto.setId(item.getId());
                    dto.setSku(item.getSku());
                    dto.setName(item.getName());
                    dto.setVariant(item.getVariant());
                    dto.setBrand(item.getBrand());
                    dto.setCategory(item.getCategory() != null ? item.getCategory().name() : null);
                    dto.setPrice(item.getPrice());
                    dto.setUnitPrice(item.getPrice());
                    dto.setCurrency(item.getCurrency());
                    dto.setWarehouse(item.getWarehouse());
                    dto.setWarehouseCode(item.getWarehouseCode());
                    dto.setLocation(item.getLocation());
                    dto.setWarehouseLocation(item.getWarehouse()
                            + (item.getLocation() != null && !item.getLocation().isBlank()
                                    ? " (" + item.getLocation() + ")" : ""));
                    dto.setAvailableQuantity(avail);
                    dto.setInStock(avail > 0);
                    dto.setStockStatus(item.getStockStatus() != null ? item.getStockStatus().name() : null);
                    return dto;
                })
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<LocationDto> getCustomerHubs() {
        if (locationRepository == null) {
            return List.of();
        }
        String orgId = TenantContext.resolveCurrentOrganizationId();
        return locationRepository.findByOrganizationId(orgId).stream()
                .sorted(Comparator.comparing(Location::getCity, String.CASE_INSENSITIVE_ORDER))
                .map(loc -> {
                    LocationDto dto = new LocationDto();
                    dto.setId(loc.getId());
                    dto.setCode(loc.getCode());
                    dto.setName(loc.getName());
                    dto.setCity(loc.getCity());
                    dto.setState(loc.getState());
                    dto.setCountry(loc.getCountry());
                    return dto;
                })
                .collect(Collectors.toList());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderDto create(OrderCreateRequest request) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        CustomUserDetails currentUser = TenantContext.resolveCurrentUser();
        Long ownerUserId = currentUser != null ? currentUser.getId() : null;
        return createInternal(request, orgId, ownerUserId, true, null, null, null, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderDto createCustomerOrder(OrderCreateRequest request) {
        CustomUserDetails currentUser = TenantContext.resolveCurrentUser();
        if (currentUser == null || currentUser.getId() == null) {
            throw new IllegalArgumentException("Authenticated customer required");
        }
        boolean hasCatalogItem = request.getInventoryItemId() != null
                || (request.getItemSku() != null && !request.getItemSku().isBlank())
                || (request.getItems() != null && !request.getItems().isEmpty());
        String targetOrg = hasCatalogItem ? TenantContext.resolveCurrentOrganizationId() : TenantContext.DEFAULT_ORGANIZATION_ID;
        return createInternal(request, targetOrg, currentUser.getId(), hasCatalogItem, null, null, null, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderDto createCustomerOrder(CustomerOrderRequest request) {
        CustomUserDetails currentUser = TenantContext.resolveCurrentUser();
        if (currentUser == null || currentUser.getId() == null) {
            throw new IllegalArgumentException("Authenticated customer required");
        }
        OrderCreateRequest converted = new OrderCreateRequest();
        String ref = (request.getOrderReference() != null && !request.getOrderReference().isBlank())
                ? request.getOrderReference().trim().toUpperCase(Locale.ROOT)
                : ("ORD-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT));
        String customerName = (request.getCustomer() != null && !request.getCustomer().isBlank())
                ? request.getCustomer().trim()
                : (request.getRecipientName() != null && !request.getRecipientName().isBlank()
                        ? request.getRecipientName().trim()
                        : currentUser.getUsername());
        String destCity = (request.getDestinationCity() != null && !request.getDestinationCity().isBlank())
                ? request.getDestinationCity().trim()
                : (request.getLocation() != null && !request.getLocation().isBlank()
                        ? request.getLocation().trim()
                        : "Unspecified");
        converted.setOrderReference(ref);
        converted.setCustomer(customerName);
        converted.setLocation(destCity);
        converted.setDestinationCity(destCity);
        converted.setDispatchDate(request.getDispatchDate());
        converted.setInventoryItemId(request.getInventoryItemId());
        converted.setItemSku(request.getItemSku());
        converted.setItemName(request.getItemName());
        converted.setQuantity(request.getQuantity());
        converted.setItems(request.getItems());

        boolean hasCatalogItem = request.getInventoryItemId() != null
                || (request.getItemSku() != null && !request.getItemSku().isBlank())
                || (request.getItems() != null && !request.getItems().isEmpty());
        String targetOrg = hasCatalogItem ? TenantContext.resolveCurrentOrganizationId() : TenantContext.DEFAULT_ORGANIZATION_ID;
        return createInternal(converted, targetOrg, currentUser.getId(), hasCatalogItem,
                request.getOriginHub(), request.getRecipientName(), request.getRecipientPhone(), request.getNotes());
    }

    private OrderDto createInternal(OrderCreateRequest request,
                                    String orgId,
                                    Long ownerUserId,
                                    boolean allowInventoryReservation,
                                    String originHub,
                                    String recipientName,
                                    String recipientPhone,
                                    String notes) {
        if (orderRepository.existsByOrderReferenceAndOrganizationId(request.getOrderReference(), orgId)) {
            throw new IllegalArgumentException("Order reference already exists: " + request.getOrderReference());
        }
        Order order = new Order(request.getOrderReference(), request.getCustomer(),
                request.getLocation(), request.getDispatchDate() != null ? request.getDispatchDate() : Instant.now());
        order.setOrganizationId(orgId);
        order.setOwnerUserId(ownerUserId);
        order.setStatus(Status.PENDING);
        order.setOriginHub(originHub != null && !originHub.isBlank() ? originHub.trim() : null);
        order.setDestinationCity(request.getDestinationCity() != null && !request.getDestinationCity().isBlank()
                ? request.getDestinationCity().trim()
                : request.getLocation());
        order.setRecipientName(recipientName != null && !recipientName.isBlank() ? recipientName.trim() : request.getCustomer());
        order.setRecipientPhone(recipientPhone != null && !recipientPhone.isBlank() ? recipientPhone.trim() : null);
        order.setNotes(notes != null && !notes.isBlank() ? notes.trim() : null);

        List<OrderItemRequest> requestedItems = allowInventoryReservation
                ? normalizeOrderItems(request, orgId)
                : List.of();
        if (!requestedItems.isEmpty()) {
            if (inventoryService == null) {
                throw new IllegalStateException("InventoryService unavailable for stock reservation");
            }
            Map<Long, InventoryItem> reservedItems = inventoryService.reserveStockBatch(
                    requestedItems, order.getOrderReference(), orgId);

            int totalQty = 0;
            InventoryItem primaryItem = null;
            for (OrderItemRequest itemReq : requestedItems) {
                InventoryItem invItem = reservedItems.get(itemReq.getInventoryItemId());
                if (primaryItem == null) {
                    primaryItem = invItem;
                }
                order.addItem(new OrderItem(invItem, itemReq.getQuantity()));
                totalQty += itemReq.getQuantity();
            }
            if (requestedItems.size() == 1) {
                order.setInventoryItemId(requestedItems.get(0).getInventoryItemId());
            }
            if (primaryItem != null) {
                order.setItemSku(primaryItem.getSku());
                order.setItemName(primaryItem.getName());
            }
            order.setQuantity(totalQty);
            order.setReservationState(ReservationState.RESERVED);
        } else {
            order.setItemSku(request.getItemSku() != null && !request.getItemSku().isBlank()
                    ? request.getItemSku().trim().toUpperCase(Locale.ROOT) : null);
            order.setItemName(request.getItemName() != null && !request.getItemName().isBlank()
                    ? request.getItemName().trim() : null);
            order.setQuantity(request.getQuantity() != null && request.getQuantity() > 0 ? request.getQuantity() : 0);
            order.setReservationState(ReservationState.NONE);
        }

        order = orderRepository.save(order);
        orderRepository.flush();

        recordOperation(
                String.valueOf(order.getId()),
                "ORDER_CREATED",
                null,
                order.getVersion(),
                null,
                snapshot(order),
                "status: NONE -> " + order.getStatus().name()
                        + ", reservation: " + order.getReservationState().name(),
                order.getOrderReference(),
                "Order created: " + order.getOrderReference()
                        + (order.getReservationState() == ReservationState.RESERVED
                        ? " (reserved qty=" + order.getQuantity() + ")" : "")
        );
        OrderDto dto = toDto(order);
        publishOrderBroadcast(order, dto, null, "ORDER_CREATED");
        return dto;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderDto updateStatus(Long id, OrderStatusUpdateRequest request) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Order order = orderRepository.findByIdAndOrganizationIdForUpdate(id, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + id));
        if (request.getVersion() != null && !request.getVersion().equals(order.getVersion())) {
            throw new StaleStateConflictException(
                    "Order " + order.getOrderReference() + " was modified concurrently (expected v"
                            + request.getVersion() + ", current v" + order.getVersion() + ")",
                    order.getVersion());
        }

        Long prevVersion = order.getVersion();
        Map<String, Object> prevState = snapshot(order);
        Status previous = order.getStatus();
        Status next = Status.valueOf(request.getStatus().toUpperCase(Locale.ROOT));
        assertValidOrderTransition(previous, next);

        applyReservationTransitionOnOrderStatus(order, next);
        if (next == Status.RTO_REQUESTED && order.getRtoRequestedAt() == null) {
            order.setRtoRequestedAt(Instant.now());
        } else if (next == Status.RTO_COMPLETED) {
            order.setRtoCompletedAt(Instant.now());
        } else if (next == Status.CANCELLED && order.getCancelledAt() == null) {
            order.setCancelledAt(Instant.now());
        }
        order.setStatus(next);
        order = orderRepository.save(order);
        orderRepository.flush();

        if (next == Status.CANCELLED || next == Status.DELIVERED || next == Status.RTO_COMPLETED
                || next == Status.RTO_REQUESTED || next == Status.OUT_FOR_DELIVERY || next == Status.DELAYED) {
            Shipment linkedShipment = findLockedShipmentForOrder(order);
            if (linkedShipment != null) {
                Shipment.Status targetShipStatus = Shipment.Status.valueOf(next.name());
                if (next == Status.DELIVERED && linkedShipment.getStatus() != Shipment.Status.DELIVERED) {
                    linkedShipment.setStatus(Shipment.Status.DELIVERED);
                    linkedShipment.setProgress(100);
                    shipmentRepository.saveAndFlush(linkedShipment);
                } else if (next == Status.RTO_COMPLETED && linkedShipment.getStatus() != Shipment.Status.RTO_COMPLETED) {
                    linkedShipment.setStatus(Shipment.Status.RTO_COMPLETED);
                    linkedShipment.setRtoCompletedAt(Instant.now());
                    shipmentRepository.saveAndFlush(linkedShipment);
                } else if (next == Status.CANCELLED && linkedShipment.getStatus() != Shipment.Status.CANCELLED) {
                    linkedShipment.setStatus(Shipment.Status.CANCELLED);
                    shipmentRepository.saveAndFlush(linkedShipment);
                } else if (next == Status.RTO_REQUESTED && linkedShipment.getStatus() != Shipment.Status.RTO_REQUESTED) {
                    linkedShipment.setStatus(Shipment.Status.RTO_REQUESTED);
                    if (linkedShipment.getRtoRequestedAt() == null) {
                        linkedShipment.setRtoRequestedAt(Instant.now());
                    }
                    shipmentRepository.saveAndFlush(linkedShipment);
                } else if ((next == Status.OUT_FOR_DELIVERY || next == Status.DELAYED)
                        && linkedShipment.getStatus() != targetShipStatus) {
                    linkedShipment.setStatus(targetShipStatus);
                    shipmentRepository.saveAndFlush(linkedShipment);
                }
                if (next == Status.CANCELLED || next == Status.DELIVERED || next == Status.RTO_COMPLETED) {
                    releaseVehicleIfAssigned(linkedShipment);
                }
            }
        }

        recordOperation(
                String.valueOf(order.getId()),
                "ORDER_STATUS_UPDATED",
                prevVersion,
                order.getVersion(),
                prevState,
                snapshot(order),
                "status: " + previous.name() + " -> " + next.name(),
                order.getOrderReference(),
                "Order " + order.getOrderReference() + " status changed from " + previous + " to " + next
        );
        OrderDto dto = toDto(order);
        publishOrderBroadcast(order, dto, null, "ORDER_STATUS_UPDATED");
        return dto;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderDto dispatchOrder(Long id, OrderDispatchRequest request) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Order order = orderRepository.findByIdAndOrganizationIdForUpdate(id, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + id));
        if (request != null && request.getVersion() != null && !request.getVersion().equals(order.getVersion())) {
            throw new StaleStateConflictException(
                    "Order " + order.getOrderReference() + " was modified concurrently (expected v"
                            + request.getVersion() + ", current v" + order.getVersion() + ")",
                    order.getVersion());
        }
        if (order.getStatus() == Status.CANCELLED || order.getStatus() == Status.DELIVERED
                || order.getStatus() == Status.RTO_COMPLETED || order.getStatus() == Status.RTO_REQUESTED
                || order.getStatus() == Status.IN_TRANSIT || order.getStatus() == Status.OUT_FOR_DELIVERY
                || order.getStatus() == Status.DELAYED || order.getShipmentId() != null) {
            throw new InvalidStateTransitionException(
                    "Order " + order.getOrderReference() + " cannot be dispatched in status " + order.getStatus().name(),
                    order.getStatus().name(),
                    Status.IN_TRANSIT.name());
        }
        if (shipmentRepository == null) {
            throw new IllegalStateException("ShipmentRepository unavailable for dispatch");
        }

        Long prevVersion = order.getVersion();
        Map<String, Object> prevState = snapshot(order);
        Status prevStatus = order.getStatus();

        String originCity = request != null && request.getOrigin() != null && !request.getOrigin().isBlank()
                ? request.getOrigin().trim()
                : resolveOriginCityForOrder(order, orgId);
        String destCity = request != null && request.getDestination() != null && !request.getDestination().isBlank()
                ? request.getDestination().trim()
                : (order.getDestinationCity() != null && !order.getDestinationCity().isBlank()
                        ? order.getDestinationCity()
                        : order.getLocation());

        String shipmentCode = request != null && request.getShipmentCode() != null && !request.getShipmentCode().isBlank()
                ? request.getShipmentCode().trim().toUpperCase(Locale.ROOT)
                : ("SHP-" + order.getOrderReference());
        if (shipmentRepository.existsByShipmentCodeAndOrganizationId(shipmentCode, orgId)) {
            shipmentCode = shipmentCode + "-" + (System.currentTimeMillis() % 10000);
        }

        Vehicle vehicle = null;
        if (request != null && request.getVehicleCode() != null && !request.getVehicleCode().isBlank()
                && vehicleRepository != null) {
            vehicle = vehicleRepository.findByVehicleCodeAndOrganizationIdForUpdate(
                            request.getVehicleCode().trim(), orgId)
                    .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found: " + request.getVehicleCode()));
        }

        DeliveryPartner partner = null;
        if (request != null && deliveryPartnerRepository != null) {
            if (request.getDeliveryPartnerId() != null) {
                partner = deliveryPartnerRepository.findByIdAndOrganizationId(request.getDeliveryPartnerId(), orgId)
                        .orElseThrow(() -> new ResourceNotFoundException(
                                "Delivery partner not found: " + request.getDeliveryPartnerId()));
            } else if (request.getDeliveryPartnerCode() != null && !request.getDeliveryPartnerCode().isBlank()) {
                partner = deliveryPartnerRepository.findByPartnerCodeAndOrganizationId(
                                request.getDeliveryPartnerCode().trim().toUpperCase(Locale.ROOT), orgId)
                        .orElseThrow(() -> new ResourceNotFoundException(
                                "Delivery partner not found: " + request.getDeliveryPartnerCode()));
            }
        }

        Shipment shipment = new Shipment(shipmentCode, originCity, destCity);
        shipment.setOrganizationId(orgId);
        shipment.setOrder(order);
        shipment.setOwnerUserId(order.getOwnerUserId());
        shipment.setVehicle(vehicle);
        shipment.setDeliveryPartner(partner);
        shipment.setStatus(Shipment.Status.IN_TRANSIT);
        shipment.setProgress(15);

        if (locationRepository != null) {
            locationRepository.findByCityIgnoreCaseAndOrganizationId(originCity, orgId).ifPresent(loc -> {
                shipment.setSourceLat(loc.getLatitude());
                shipment.setSourceLng(loc.getLongitude());
            });
            locationRepository.findByCityIgnoreCaseAndOrganizationId(destCity, orgId).ifPresent(loc -> {
                shipment.setDestLat(loc.getLatitude());
                shipment.setDestLng(loc.getLongitude());
            });
        }

        Shipment savedShipment = shipmentRepository.saveAndFlush(shipment);
        if (vehicle != null && vehicleRepository != null) {
            vehicle.setStatus(Vehicle.Status.ON_ROUTE);
            vehicleRepository.saveAndFlush(vehicle);
        }

        commitReservationForOrder(order, savedShipment.getShipmentCode());
        order.setShipmentId(savedShipment.getId());
        order.setStatus(Status.IN_TRANSIT);
        order = orderRepository.saveAndFlush(order);

        recordOperation(
                String.valueOf(order.getId()),
                "ORDER_DISPATCHED",
                prevVersion,
                order.getVersion(),
                prevState,
                snapshot(order),
                "status: " + prevStatus.name() + " -> IN_TRANSIT, shipment: " + savedShipment.getShipmentCode(),
                order.getOrderReference(),
                "Order " + order.getOrderReference() + " dispatched via " + savedShipment.getShipmentCode()
                        + (partner != null ? " (" + partner.getName() + ")" : "")
        );
        OrderDto dto = toDto(order);
        publishOrderBroadcast(order, dto, savedShipment, "ORDER_DISPATCHED");
        return dto;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderDto cancelOrder(Long id, OrderCancelRequest request, boolean customerScoped) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Order order;
        if (customerScoped) {
            Long ownerId = resolveCustomerOwnerIdOrNull();
            order = orderRepository.findByIdAndOrganizationIdAndOwnerUserIdForUpdate(id, orgId, ownerId)
                    .or(() -> !TenantContext.DEFAULT_ORGANIZATION_ID.equals(orgId)
                            ? orderRepository.findByIdAndOrganizationIdAndOwnerUserIdForUpdate(
                                    id, TenantContext.DEFAULT_ORGANIZATION_ID, ownerId)
                            : java.util.Optional.empty())
                    .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + id));
        } else {
            order = orderRepository.findByIdAndOrganizationIdForUpdate(id, orgId)
                    .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + id));
        }

        if (request != null && request.getVersion() != null && !request.getVersion().equals(order.getVersion())) {
            throw new StaleStateConflictException(
                    "Order " + order.getOrderReference() + " was modified concurrently (expected v"
                            + request.getVersion() + ", current v" + order.getVersion() + ")",
                    order.getVersion());
        }
        if (order.getStatus() == Status.DELIVERED || order.getStatus() == Status.CANCELLED
                || order.getStatus() == Status.RTO_COMPLETED) {
            throw new InvalidStateTransitionException(
                    "Cannot cancel order in status " + order.getStatus().name(),
                    order.getStatus().name(),
                    Status.CANCELLED.name());
        }

        Shipment linkedShipment = findLockedShipmentForOrder(order);
        if (linkedShipment != null && linkedShipment.getStatus() == Shipment.Status.DELIVERED) {
            throw new InvalidStateTransitionException(
                    "Cannot cancel order whose shipment is already DELIVERED",
                    order.getStatus().name(),
                    Status.CANCELLED.name());
        }

        Long prevVersion = order.getVersion();
        Map<String, Object> prevState = snapshot(order);
        Status prevStatus = order.getStatus();

        CustomUserDetails currentUser = TenantContext.resolveCurrentUser();
        String actorRole = currentUser != null && currentUser.getUser() != null
                ? currentUser.getUser().getRole().name()
                : (customerScoped ? "CUSTOMER" : "OPERATOR");
        String reason = request != null && request.getReason() != null && !request.getReason().isBlank()
                ? request.getReason().trim()
                : "Cancelled by " + actorRole.toLowerCase(Locale.ROOT);

        restoreOrReleaseStockForOrder(order, order.getOrderReference());
        order.setStatus(Status.CANCELLED);
        order.setCancellationReason(reason);
        order.setCancelledByRole(actorRole);
        order.setCancelledAt(Instant.now());
        order = orderRepository.saveAndFlush(order);

        if (linkedShipment != null && linkedShipment.getStatus() != Shipment.Status.CANCELLED) {
            linkedShipment.setStatus(Shipment.Status.CANCELLED);
            shipmentRepository.saveAndFlush(linkedShipment);
            releaseVehicleIfAssigned(linkedShipment);
        }

        recordOperation(
                String.valueOf(order.getId()),
                "ORDER_CANCELLED",
                prevVersion,
                order.getVersion(),
                prevState,
                snapshot(order),
                "status: " + prevStatus.name() + " -> CANCELLED (" + actorRole + ")",
                order.getOrderReference(),
                "Order " + order.getOrderReference() + " cancelled by " + actorRole + ": " + reason
        );
        OrderDto dto = toDto(order);
        publishOrderBroadcast(order, dto, linkedShipment, "ORDER_CANCELLED");
        return dto;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderDto confirmDelivery(Long id, Long expectedVersion, boolean customerScoped) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Order order;
        if (customerScoped) {
            Long ownerId = resolveCustomerOwnerIdOrNull();
            order = orderRepository.findByIdAndOrganizationIdAndOwnerUserIdForUpdate(id, orgId, ownerId)
                    .or(() -> !TenantContext.DEFAULT_ORGANIZATION_ID.equals(orgId)
                            ? orderRepository.findByIdAndOrganizationIdAndOwnerUserIdForUpdate(
                                    id, TenantContext.DEFAULT_ORGANIZATION_ID, ownerId)
                            : java.util.Optional.empty())
                    .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + id));
        } else {
            order = orderRepository.findByIdAndOrganizationIdForUpdate(id, orgId)
                    .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + id));
        }

        if (expectedVersion != null && !expectedVersion.equals(order.getVersion())) {
            throw new StaleStateConflictException(
                    "Order " + order.getOrderReference() + " was modified concurrently",
                    order.getVersion());
        }
        if (order.getStatus() != Status.IN_TRANSIT && order.getStatus() != Status.OUT_FOR_DELIVERY
                && order.getStatus() != Status.DELAYED && order.getStatus() != Status.CONFIRMED) {
            throw new InvalidStateTransitionException(
                    "Customer cannot confirm delivery while order is in status " + order.getStatus().name()
                            + ". Delivery confirmation is only allowed once the shipment is IN_TRANSIT, OUT_FOR_DELIVERY, DELAYED, or CONFIRMED.",
                    order.getStatus().name(),
                    Status.DELIVERED.name());
        }

        Long prevVersion = order.getVersion();
        Map<String, Object> prevState = snapshot(order);
        Status prevStatus = order.getStatus();

        commitReservationForOrder(order, order.getOrderReference());
        order.setStatus(Status.DELIVERED);
        order = orderRepository.saveAndFlush(order);

        Shipment linkedShipment = findLockedShipmentForOrder(order);
        if (linkedShipment != null && linkedShipment.getStatus() != Shipment.Status.DELIVERED
                && linkedShipment.getStatus() != Shipment.Status.CANCELLED) {
            linkedShipment.setStatus(Shipment.Status.DELIVERED);
            linkedShipment.setProgress(100);
            shipmentRepository.saveAndFlush(linkedShipment);
            releaseVehicleIfAssigned(linkedShipment);
        }

        recordOperation(
                String.valueOf(order.getId()),
                "ORDER_DELIVERY_CONFIRMED",
                prevVersion,
                order.getVersion(),
                prevState,
                snapshot(order),
                "status: " + prevStatus.name() + " -> DELIVERED",
                order.getOrderReference(),
                "Delivery confirmed for order " + order.getOrderReference()
        );
        OrderDto dto = toDto(order);
        publishOrderBroadcast(order, dto, linkedShipment, "ORDER_DELIVERY_CONFIRMED");
        return dto;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void restoreOrReleaseStockForOrder(Order lockedOrder, String referenceCode) {
        if (lockedOrder == null || inventoryService == null) {
            return;
        }
        if (lockedOrder.getReservationState() == ReservationState.RESERVED) {
            releaseReservationForOrder(lockedOrder, referenceCode);
        } else if (lockedOrder.getReservationState() == ReservationState.COMMITTED) {
            Map<Long, Integer> itemQuantities = extractItemQuantities(lockedOrder);
            if (!itemQuantities.isEmpty()) {
                inventoryService.restoreCommittedBatch(itemQuantities, referenceCode, lockedOrder.getOrganizationId());
            }
            lockedOrder.setReservationState(ReservationState.RELEASED);
            orderRepository.saveAndFlush(lockedOrder);
        }
    }

    private void releaseVehicleIfAssigned(Shipment shipment) {
        if (shipment != null && shipment.getVehicle() != null && vehicleRepository != null) {
            Vehicle vehicle = shipment.getVehicle();
            vehicle.setStatus(Vehicle.Status.AVAILABLE);
            vehicleRepository.saveAndFlush(vehicle);
        }
    }

    @Transactional(readOnly = true)
    public OrderRadialTelemetryResponse getOrderRadialTelemetry(boolean customerScoped) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Long customerOwnerId = resolveCustomerOwnerIdOrNull();
        List<Object[]> rows;
        if (customerScoped || customerOwnerId != null) {
            if (customerOwnerId == null) {
                CustomUserDetails currentUser = TenantContext.resolveCurrentUser();
                customerOwnerId = currentUser != null ? currentUser.getId() : null;
            }
            if (customerOwnerId == null) {
                throw new org.springframework.security.access.AccessDeniedException("Authenticated customer required");
            }
            rows = orderRepository.summarizeByStatusForCustomer(orgId, customerOwnerId);
        } else {
            rows = orderRepository.summarizeByStatusForOrganization(orgId);
        }

        long delivered = 0L;
        long inTransit = 0L;
        long pending = 0L;
        long rtoOrCancelled = 0L;
        long activeReserveUnits = 0L;

        if (rows != null) {
            for (Object[] row : rows) {
                if (row == null || row.length < 3 || !(row[0] instanceof Status status)) {
                    continue;
                }
                long count = row[1] instanceof Number n ? n.longValue() : 0L;
                long qtySum = row[2] instanceof Number n ? n.longValue() : 0L;
                switch (status) {
                    case DELIVERED -> delivered += count;
                    case IN_TRANSIT, OUT_FOR_DELIVERY, DELAYED -> {
                        inTransit += count;
                        activeReserveUnits += Math.max(0L, qtySum);
                    }
                    case PENDING, CONFIRMED -> {
                        pending += count;
                        activeReserveUnits += Math.max(0L, qtySum);
                    }
                    case RTO_REQUESTED, RTO_COMPLETED, CANCELLED -> rtoOrCancelled += count;
                }
            }
        }

        long totalOrders = delivered + inTransit + pending + rtoOrCancelled;
        double deliveredPct = totalOrders == 0 ? 0.0 : Math.round((delivered * 1000.0) / totalOrders) / 10.0;
        double inTransitPct = totalOrders == 0 ? 0.0 : Math.round((inTransit * 1000.0) / totalOrders) / 10.0;
        double pendingPct = totalOrders == 0 ? 0.0 : Math.round((pending * 1000.0) / totalOrders) / 10.0;
        double rtoOrCancelledPct = totalOrders == 0 ? 0.0 : Math.round((rtoOrCancelled * 1000.0) / totalOrders) / 10.0;
        long resolved = delivered + rtoOrCancelled;
        double completionRate = resolved == 0 ? 0.0 : Math.round((delivered * 1000.0) / resolved) / 10.0;

        return new OrderRadialTelemetryResponse(
                totalOrders,
                delivered,
                deliveredPct,
                inTransit,
                inTransitPct,
                pending,
                pendingPct,
                rtoOrCancelled,
                rtoOrCancelledPct,
                completionRate,
                activeReserveUnits);
    }

    public void publishOrderBroadcast(Order order, OrderDto orderDto, Shipment linkedShipment, String eventType) {
        if (webSocketBridge == null || order == null) {
            return;
        }
        String orgId = TenantContext.normalizeOrganizationId(order.getOrganizationId());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", eventType);
        payload.put("orderId", order.getId());
        payload.put("orderReference", order.getOrderReference());
        payload.put("status", order.getStatus() != null ? order.getStatus().name() : null);
        payload.put("shipmentId", orderDto != null ? orderDto.getShipmentId() : order.getShipmentId());
        payload.put("shipmentCode", orderDto != null ? orderDto.getShipmentCode() : null);
        payload.put("organizationId", orgId);
        payload.put("timestamp", Instant.now().toString());

        Map<String, Object> shipPayload = null;
        Long linkedShipmentId = null;
        if (linkedShipment != null) {
            linkedShipmentId = linkedShipment.getId();
            shipPayload = new LinkedHashMap<>();
            shipPayload.put("type", eventType);
            shipPayload.put("shipmentId", linkedShipment.getId());
            shipPayload.put("shipmentCode", linkedShipment.getShipmentCode());
            shipPayload.put("orderId", order.getId());
            shipPayload.put("status", linkedShipment.getStatus() != null ? linkedShipment.getStatus().name() : null);
            shipPayload.put("progress", linkedShipment.getProgress());
            shipPayload.put("organizationId", orgId);
            shipPayload.put("timestamp", Instant.now().toString());
        }

        String ownerEmail = null;
        if (order.getOwnerUserId() != null && userRepository != null) {
            ownerEmail = userRepository.findById(order.getOwnerUserId())
                    .map(com.example.demo.entity.User::getEmail)
                    .filter(email -> email != null && !email.isBlank())
                    .orElse(null);
        }

        final Map<String, Object> finalShipPayload = shipPayload;
        final Long finalLinkedShipmentId = linkedShipmentId;
        final String finalOwnerEmail = ownerEmail;
        runAfterCommit(() -> {
            webSocketBridge.broadcastToOrganization(orgId, "/topic/org/" + orgId + "/orders", payload);
            if (finalShipPayload != null) {
                webSocketBridge.broadcastToOrganization(orgId, "/topic/org/" + orgId + "/shipments", finalShipPayload);
                if (finalLinkedShipmentId != null) {
                    webSocketBridge.broadcastToOrganization(
                            orgId, "/topic/org/" + orgId + "/shipments/" + finalLinkedShipmentId, finalShipPayload);
                }
            }
            if (finalOwnerEmail != null) {
                webSocketBridge.sendToUser(finalOwnerEmail, "/queue/orders", payload);
            }
        });
    }

    private void runAfterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    private Shipment findLockedShipmentForOrder(Order order) {
        if (shipmentRepository == null || order == null) {
            return null;
        }
        String orderOrgId = TenantContext.normalizeOrganizationId(order.getOrganizationId());
        if (order.getShipmentId() != null) {
            Shipment byId = shipmentRepository.findByIdAndOrganizationIdForUpdate(order.getShipmentId(), orderOrgId)
                    .orElse(null);
            if (byId != null) {
                return byId;
            }
        }
        return shipmentRepository.findByOrderIdAndOrganizationIdForUpdate(order.getId(), orderOrgId).orElse(null);
    }

    private String resolveOriginCityForOrder(Order order, String orgId) {
        Long invId = order.getInventoryItemId();
        if (invId == null && order.getItems() != null && !order.getItems().isEmpty()
                && order.getItems().get(0).getInventoryItem() != null) {
            invId = order.getItems().get(0).getInventoryItem().getId();
        }
        if (invId != null && inventoryItemRepository != null) {
            InventoryItem inv = inventoryItemRepository.findByIdAndOrganizationId(invId, orgId).orElse(null);
            if (inv != null && inv.getLocation() != null && !inv.getLocation().isBlank()) {
                return inv.getLocation().trim();
            }
        }
        return order.getLocation() != null && !order.getLocation().isBlank() ? order.getLocation() : "Mumbai";
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void commitReservationForOrder(Order lockedOrder, String referenceCode) {
        if (lockedOrder == null || lockedOrder.getReservationState() != ReservationState.RESERVED) {
            return;
        }
        Map<Long, Integer> itemQuantities = extractItemQuantities(lockedOrder);
        if (!itemQuantities.isEmpty() && inventoryService != null) {
            inventoryService.commitReservedBatch(itemQuantities, referenceCode, lockedOrder.getOrganizationId());
        }
        lockedOrder.setReservationState(ReservationState.COMMITTED);
        orderRepository.save(lockedOrder);
        orderRepository.flush();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void releaseReservationForOrder(Order lockedOrder, String referenceCode) {
        if (lockedOrder == null || lockedOrder.getReservationState() != ReservationState.RESERVED) {
            return;
        }
        Map<Long, Integer> itemQuantities = extractItemQuantities(lockedOrder);
        if (!itemQuantities.isEmpty() && inventoryService != null) {
            inventoryService.releaseReservedBatch(itemQuantities, referenceCode, lockedOrder.getOrganizationId());
        }
        lockedOrder.setReservationState(ReservationState.RELEASED);
        orderRepository.save(lockedOrder);
        orderRepository.flush();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderDto confirmCustomerDelivery(Long id, Long expectedVersion) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Long ownerId = resolveCustomerOwnerIdOrNull();
        Order order = orderRepository.findByIdAndOrganizationIdAndOwnerUserIdForUpdate(id, orgId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + id));

        if (expectedVersion != null && !expectedVersion.equals(order.getVersion())) {
            throw new StaleStateConflictException(
                    "Order " + order.getOrderReference() + " was modified concurrently",
                    order.getVersion());
        }

        if (order.getStatus() != Status.IN_TRANSIT && order.getStatus() != Status.OUT_FOR_DELIVERY
                && order.getStatus() != Status.DELAYED) {
            throw new InvalidStateTransitionException(
                    "Customer cannot confirm delivery while order is in status " + order.getStatus().name()
                            + ". Delivery confirmation is only allowed once the shipment is IN_TRANSIT, OUT_FOR_DELIVERY, or DELAYED.",
                    order.getStatus().name(),
                    Status.DELIVERED.name());
        }

        Long prevVersion = order.getVersion();
        Map<String, Object> prevState = snapshot(order);
        Status prevStatus = order.getStatus();

        commitReservationForOrder(order, order.getOrderReference());
        order.setStatus(Status.DELIVERED);
        order = orderRepository.saveAndFlush(order);

        Shipment linkedShipment = findLockedShipmentForOrder(order);
        if (linkedShipment != null && linkedShipment.getStatus() != Shipment.Status.DELIVERED
                && linkedShipment.getStatus() != Shipment.Status.CANCELLED) {
            linkedShipment.setStatus(Shipment.Status.DELIVERED);
            linkedShipment.setProgress(100);
            linkedShipment.setDeliveredByRole("CUSTOMER");
            shipmentRepository.saveAndFlush(linkedShipment);
            releaseVehicleIfAssigned(linkedShipment);
        }

        recordOperation(
                String.valueOf(order.getId()),
                "ORDER_DELIVERY_CONFIRMED",
                prevVersion,
                order.getVersion(),
                prevState,
                snapshot(order),
                "status: " + prevStatus.name() + " -> DELIVERED (customer-confirmed)",
                order.getOrderReference(),
                "Delivery confirmed by customer for order " + order.getOrderReference()
        );

        OrderDto dto = toDto(order);
        publishOrderBroadcast(order, dto, linkedShipment, "ORDER_DELIVERY_CONFIRMED");
        return dto;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderDto customerCancelOrder(Long id, String reason, Long expectedVersion) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Long ownerId = resolveCustomerOwnerIdOrNull();
        Order order = orderRepository.findByIdAndOrganizationIdAndOwnerUserIdForUpdate(id, orgId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + id));

        if (expectedVersion != null && !expectedVersion.equals(order.getVersion())) {
            throw new StaleStateConflictException(
                    "Order " + order.getOrderReference() + " was modified concurrently",
                    order.getVersion());
        }

        if (order.getStatus() == Status.DELIVERED || order.getStatus() == Status.CANCELLED
                || order.getStatus() == Status.RTO_REQUESTED || order.getStatus() == Status.RTO_COMPLETED) {
            throw new InvalidStateTransitionException(
                    "Cannot cancel order in status " + order.getStatus().name(),
                    order.getStatus().name(),
                    Status.CANCELLED.name());
        }

        Long prevVersion = order.getVersion();
        Map<String, Object> prevState = snapshot(order);
        Status prevStatus = order.getStatus();

        CustomUserDetails currentUser = TenantContext.resolveCurrentUser();
        String actorRole = currentUser != null && currentUser.getUser() != null
                ? currentUser.getUser().getRole().name()
                : "CUSTOMER";
        String cancelReason = reason != null && !reason.isBlank()
                ? reason.trim()
                : "Cancelled by " + actorRole.toLowerCase(Locale.ROOT);

        if (order.getStatus() == Status.PENDING || order.getStatus() == Status.CONFIRMED) {
            // Pre-dispatch: cancel immediately and restore stock
            restoreOrReleaseStockForOrder(order, order.getOrderReference());
            order.setStatus(Status.CANCELLED);
            order.setCancellationReason(cancelReason);
            order.setCancelledByRole(actorRole);
            order.setCancelledAt(Instant.now());
            order = orderRepository.saveAndFlush(order);

            Shipment linkedShipment = findLockedShipmentForOrder(order);
            if (linkedShipment != null && linkedShipment.getStatus() != Shipment.Status.DELIVERED
                    && linkedShipment.getStatus() != Shipment.Status.CANCELLED) {
                linkedShipment.setStatus(Shipment.Status.CANCELLED);
                shipmentRepository.saveAndFlush(linkedShipment);
                releaseVehicleIfAssigned(linkedShipment);
            }
        } else if (order.getStatus() == Status.IN_TRANSIT
                || order.getStatus() == Status.OUT_FOR_DELIVERY
                || order.getStatus() == Status.DELAYED) {
            // Post-dispatch: move to RTO_REQUESTED, do NOT restore stock yet
            order.setStatus(Status.RTO_REQUESTED);
            order.setRtoReason(cancelReason);
            order.setRtoRequestedAt(Instant.now());
            order = orderRepository.saveAndFlush(order);

            Shipment linkedShipment = findLockedShipmentForOrder(order);
            if (linkedShipment != null && linkedShipment.getStatus() != Shipment.Status.DELIVERED
                    && linkedShipment.getStatus() != Shipment.Status.CANCELLED) {
                linkedShipment.setStatus(Shipment.Status.RTO_REQUESTED);
                linkedShipment.setRtoReason(cancelReason);
                linkedShipment.setRtoRequestedAt(Instant.now());
                shipmentRepository.saveAndFlush(linkedShipment);
            }
        } else {
            throw new InvalidStateTransitionException(
                    "Cannot cancel order in status " + order.getStatus().name(),
                    order.getStatus().name(),
                    Status.CANCELLED.name());
        }

        recordOperation(
                String.valueOf(order.getId()),
                order.getStatus() == Status.CANCELLED ? "ORDER_CANCELLED" : "ORDER_RTO_REQUESTED",
                prevVersion,
                order.getVersion(),
                prevState,
                snapshot(order),
                "status: " + prevStatus.name() + " -> " + order.getStatus().name()
                        + (order.getStatus() == Status.RTO_REQUESTED ? " (RTO requested)" : ""),
                order.getOrderReference(),
                "Order " + order.getOrderReference() + " " + order.getStatus().name().toLowerCase()
                        + " by " + actorRole + ": " + cancelReason
        );

        OrderDto dto = toDto(order);
        publishOrderBroadcast(order, dto, order.getShipmentId() != null
                ? shipmentRepository.findByIdAndOrganizationId(order.getShipmentId(), orgId).orElse(null)
                : null, order.getStatus() == Status.CANCELLED ? "ORDER_CANCELLED" : "ORDER_RTO_REQUESTED");
        return dto;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ShipmentDto operatorCompletePod(Long shipmentId, String podNotes, String deliveredByRole) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Shipment shipment = shipmentRepository.findByIdAndOrganizationIdForUpdate(shipmentId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + shipmentId));

        if (shipment.getStatus() == Shipment.Status.PENDING || shipment.getStatus() == Shipment.Status.CANCELLED
                || shipment.getStatus() == Shipment.Status.RTO_REQUESTED || shipment.getStatus() == Shipment.Status.RTO_COMPLETED) {
            throw new InvalidStateTransitionException(
                    "Cannot complete POD for shipment in status " + shipment.getStatus().name(),
                    shipment.getStatus().name(),
                    Shipment.Status.DELIVERED.name());
        }

        Long prevVersion = shipment.getVersion();
        Map<String, Object> prevState = snapshotShipment(shipment);
        Shipment.Status prevStatus = shipment.getStatus();

        shipment.setStatus(Shipment.Status.DELIVERED);
        shipment.setProgress(100);
        shipment.setPodNotes(podNotes != null ? podNotes.trim() : null);
        shipment.setDeliveredByRole(deliveredByRole);
        shipment = shipmentRepository.saveAndFlush(shipment);

        // Release vehicle
        releaseVehicleIfAssigned(shipment);

        // Update linked order
        Order order = shipment.getOrder();
        if (order != null) {
            commitReservationForOrder(order, shipment.getShipmentCode());
            order.setStatus(Status.DELIVERED);
            order = orderRepository.saveAndFlush(order);
        }

        recordShipmentOperation(
                String.valueOf(shipment.getId()),
                "SHIPMENT_POD_COMPLETED",
                prevVersion,
                shipment.getVersion(),
                prevState,
                snapshotShipment(shipment),
                "status: " + prevStatus.name() + " -> DELIVERED (POD completed by " + deliveredByRole + ")",
                shipment.getShipmentCode(),
                "POD completed for shipment " + shipment.getShipmentCode() + " by " + deliveredByRole
        );

        ShipmentDto dto = toShipmentDto(shipment);
        publishShipmentBroadcast(shipment, dto, "SHIPMENT_POD_COMPLETED");
        return dto;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ShipmentDto operatorCompleteRto(Long shipmentId, String completedByRole) {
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
        Map<String, Object> prevState = snapshotShipment(shipment);
        Shipment.Status prevStatus = shipment.getStatus();

        shipment.setStatus(Shipment.Status.RTO_COMPLETED);
        shipment.setRtoCompletedAt(Instant.now());
        shipment = shipmentRepository.saveAndFlush(shipment);

        // Release vehicle
        releaseVehicleIfAssigned(shipment);

        // Restore stock on linked order
        Order order = shipment.getOrder();
        if (order != null) {
            order.setStatus(Status.RTO_COMPLETED);
            order.setRtoCompletedAt(Instant.now());
            order = orderRepository.saveAndFlush(order);

            // Restore inventory stock
            restoreOrReleaseStockForOrder(order, order.getOrderReference());
        }

        recordShipmentOperation(
                String.valueOf(shipment.getId()),
                "SHIPMENT_RTO_COMPLETED",
                prevVersion,
                shipment.getVersion(),
                prevState,
                snapshotShipment(shipment),
                "status: " + prevStatus.name() + " -> RTO_COMPLETED",
                shipment.getShipmentCode(),
                "RTO completed for shipment " + shipment.getShipmentCode() + " by " + completedByRole
        );

        ShipmentDto dto = toShipmentDto(shipment);
        publishShipmentBroadcast(shipment, dto, "SHIPMENT_RTO_COMPLETED");
        return dto;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(Long id, Long expectedVersion) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Order order = orderRepository.findByIdAndOrganizationIdForUpdate(id, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + id));
        if (expectedVersion != null && !expectedVersion.equals(order.getVersion())) {
            throw new StaleStateConflictException(
                    "Order " + order.getOrderReference() + " was modified concurrently",
                    order.getVersion());
        }
        if (order.getStatus() == Status.IN_TRANSIT
                || order.getStatus() == Status.OUT_FOR_DELIVERY
                || order.getStatus() == Status.DELAYED
                || order.getStatus() == Status.RTO_REQUESTED
                || order.getStatus() == Status.DELIVERED) {
            throw new InvalidStateTransitionException(
                    "Cannot delete order in status " + order.getStatus().name(),
                    order.getStatus().name(),
                    "DELETED");
        }
        releaseReservationForOrder(order, order.getOrderReference());

        Long prevVersion = order.getVersion();
        Map<String, Object> prevState = snapshot(order);
        String ref = order.getOrderReference();

        orderRepository.delete(order);
        orderRepository.flush();

        recordOperation(
                String.valueOf(id),
                "ORDER_DELETED",
                prevVersion,
                null,
                prevState,
                null,
                "deleted order " + ref,
                ref,
                "Order deleted: " + ref
        );
        publishOrderBroadcast(order, null, null, "ORDER_DELETED");
    }

    private void assertValidOrderTransition(Status previous, Status next) {
        Set<Status> allowed = ALLOWED_ORDER_TRANSITIONS.getOrDefault(previous, Set.of());
        if (!allowed.contains(next)) {
            throw new InvalidStateTransitionException(
                    "Invalid order state transition from " + previous + " to " + next,
                    previous.name(),
                    next.name());
        }
    }

    private void applyReservationTransitionOnOrderStatus(Order order, Status nextStatus) {
        if (inventoryService == null) {
            return;
        }
        if (nextStatus == Status.CANCELLED || nextStatus == Status.RTO_COMPLETED) {
            restoreOrReleaseStockForOrder(order, order.getOrderReference());
        } else if (order.getReservationState() == ReservationState.RESERVED
                && (nextStatus == Status.IN_TRANSIT
                || nextStatus == Status.OUT_FOR_DELIVERY
                || nextStatus == Status.DELAYED
                || nextStatus == Status.DELIVERED)) {
            Map<Long, Integer> itemQuantities = extractItemQuantities(order);
            if (!itemQuantities.isEmpty()) {
                inventoryService.commitReservedBatch(itemQuantities, order.getOrderReference(), order.getOrganizationId());
            }
            order.setReservationState(ReservationState.COMMITTED);
        }
    }

    private List<OrderItemRequest> normalizeOrderItems(OrderCreateRequest request, String orgId) {
        List<OrderItemRequest> normalized = new ArrayList<>();
        if (request.getItems() != null) {
            normalized.addAll(request.getItems());
        }
        if (request.getInventoryItemId() != null) {
            int qty = request.getQuantity() != null ? request.getQuantity() : 1;
            normalized.add(new OrderItemRequest(request.getInventoryItemId(), qty));
        } else if (normalized.isEmpty() && request.getItemSku() != null && !request.getItemSku().isBlank()
                && inventoryItemRepository != null) {
            InventoryItem bySku = inventoryItemRepository
                    .findFirstBySkuIgnoreCaseAndOrganizationId(request.getItemSku().trim(), orgId)
                    .orElseThrow(() -> new ResourceNotFoundException("Catalog SKU not found: " + request.getItemSku()));
            int qty = request.getQuantity() != null ? request.getQuantity() : 1;
            normalized.add(new OrderItemRequest(bySku.getId(), qty));
        }
        return normalized;
    }

    private Map<Long, Integer> extractItemQuantities(Order order) {
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        if (order.getItems() != null && !order.getItems().isEmpty()) {
            for (OrderItem item : order.getItems()) {
                if (item.getInventoryItem() != null && item.getInventoryItem().getId() != null
                        && item.getQuantity() != null && item.getQuantity() > 0) {
                    quantities.merge(item.getInventoryItem().getId(), item.getQuantity(), Integer::sum);
                }
            }
        } else if (order.getInventoryItemId() != null && order.getQuantity() != null && order.getQuantity() > 0) {
            quantities.put(order.getInventoryItemId(), order.getQuantity());
        }
        return quantities;
    }

    private Map<String, Object> snapshot(Order order) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("orderReference", order.getOrderReference());
        map.put("customer", order.getCustomer());
        map.put("location", order.getLocation());
        map.put("status", order.getStatus() != null ? order.getStatus().name() : null);
        map.put("reservationState", order.getReservationState() != null ? order.getReservationState().name() : null);
        map.put("quantity", order.getQuantity());
        return map;
    }

    // ==================== Shipment snapshot & DTO helpers ====================

    private Map<String, Object> snapshotShipment(Shipment shipment) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("shipmentCode", shipment.getShipmentCode());
        map.put("origin", shipment.getOrigin());
        map.put("destination", shipment.getDestination());
        map.put("status", shipment.getStatus() != null ? shipment.getStatus().name() : null);
        map.put("progress", shipment.getProgress());
        map.put("vehicleCode", shipment.getVehicle() != null ? shipment.getVehicle().getVehicleCode() : null);
        map.put("rtoReason", shipment.getRtoReason());
        map.put("rtoRequestedAt", shipment.getRtoRequestedAt());
        map.put("rtoCompletedAt", shipment.getRtoCompletedAt());
        map.put("podNotes", shipment.getPodNotes());
        map.put("deliveredByRole", shipment.getDeliveredByRole());
        return map;
    }

    private ShipmentDto toShipmentDto(Shipment shipment) {
        ShipmentDto dto = new ShipmentDto();
        dto.setId(shipment.getId());
        dto.setVersion(shipment.getVersion());
        dto.setShipmentCode(shipment.getShipmentCode());
        dto.setOrigin(shipment.getOrigin());
        dto.setDestination(shipment.getDestination());
        dto.setStatus(shipment.getStatus() != null ? shipment.getStatus().name() : null);
        dto.setProgress(shipment.getProgress());
        dto.setSourceLat(shipment.getSourceLat());
        dto.setSourceLng(shipment.getSourceLng());
        dto.setDestLat(shipment.getDestLat());
        dto.setDestLng(shipment.getDestLng());
        if (shipment.getVehicle() != null) {
            dto.setVehicleCode(shipment.getVehicle().getVehicleCode());
            dto.setDriverName(shipment.getVehicle().getDriverName());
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

    private void publishShipmentBroadcast(Shipment shipment, ShipmentDto dto, String eventType) {
        if (webSocketBridge == null || shipment == null) {
            return;
        }
        String orgId = TenantContext.normalizeOrganizationId(shipment.getOrganizationId());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", eventType);
        payload.put("shipmentId", shipment.getId());
        payload.put("shipmentCode", shipment.getShipmentCode());
        payload.put("orderId", shipment.getOrder() != null ? shipment.getOrder().getId() : null);
        payload.put("status", shipment.getStatus() != null ? shipment.getStatus().name() : null);
        payload.put("progress", shipment.getProgress());
        payload.put("organizationId", orgId);
        payload.put("timestamp", Instant.now().toString());
        webSocketBridge.broadcastToOrganization(orgId, "/topic/org/" + orgId + "/shipments", payload);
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
                    "ORDER", entityId, action, previousVersion, newVersion,
                    previousState, newState, deltaSummary, referenceCode, summary);
        }
    }

    private void recordShipmentOperation(String entityId,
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

    private OrderDto toDto(Order order) {
        Shipment preloaded = null;
        if (shipmentRepository != null && order.getId() != null) {
            String orgId = TenantContext.normalizeOrganizationId(order.getOrganizationId());
            preloaded = order.getShipmentId() != null
                    ? shipmentRepository.findByIdAndOrganizationId(order.getShipmentId(), orgId).orElse(null)
                    : shipmentRepository.findByOrderIdAndOrganizationId(order.getId(), orgId).orElse(null);
        }
        return toDto(order, preloaded);
    }

    private OrderDto toDto(Order order, Shipment linked) {
        OrderDto dto = modelMapper.map(order, OrderDto.class);
        if (dto.getVersion() == null) {
            dto.setVersion(order.getVersion());
        }
        if (order.getReservationState() != null) {
            dto.setReservationState(order.getReservationState().name());
        }
        if (order.getItems() != null && !order.getItems().isEmpty()) {
            List<OrderItemDto> itemDtos = order.getItems().stream().map(oi -> {
                OrderItemDto itemDto = new OrderItemDto();
                itemDto.setId(oi.getId());
                if (oi.getInventoryItem() != null) {
                    itemDto.setInventoryItemId(oi.getInventoryItem().getId());
                    itemDto.setSku(oi.getInventoryItem().getSku());
                    itemDto.setItemName(oi.getInventoryItem().getName());
                }
                itemDto.setQuantity(oi.getQuantity());
                itemDto.setUnitPrice(oi.getUnitPrice());
                itemDto.setVersion(oi.getVersion());
                return itemDto;
            }).collect(Collectors.toList());
            dto.setItems(itemDtos);
        }
        dto.setItemSku(order.getItemSku());
        dto.setItemName(order.getItemName());
        dto.setOriginHub(order.getOriginHub());
        dto.setDestinationCity(order.getDestinationCity());
        dto.setRecipientName(order.getRecipientName());
        dto.setRecipientPhone(order.getRecipientPhone());
        dto.setNotes(order.getNotes());
        dto.setCancellationReason(order.getCancellationReason());
        dto.setCancelledByRole(order.getCancelledByRole());
        dto.setCancelledAt(order.getCancelledAt());
        dto.setShipmentId(order.getShipmentId());
        if (linked != null) {
            dto.setShipmentId(linked.getId());
            dto.setShipmentCode(linked.getShipmentCode());
            dto.setShipmentStatus(linked.getStatus() != null ? linked.getStatus().name() : null);
            dto.setShipmentProgress(linked.getProgress());
            if (linked.getDeliveryPartner() != null) {
                dto.setDeliveryPartnerName(linked.getDeliveryPartner().getName());
            }
        }
        return dto;
    }

    private PageResponse<OrderDto> mapPage(Page<Order> page) {
        List<Order> orders = page.getContent();
        Map<Long, Shipment> byShipmentId = new LinkedHashMap<>();
        Map<Long, Shipment> byOrderId = new LinkedHashMap<>();
        if (shipmentRepository != null && !orders.isEmpty()) {
            String orgId = TenantContext.normalizeOrganizationId(orders.get(0).getOrganizationId());
            List<Long> shipmentIds = orders.stream()
                    .map(Order::getShipmentId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            if (!shipmentIds.isEmpty()) {
                for (Shipment s : shipmentRepository.findByOrganizationIdAndIdIn(orgId, shipmentIds)) {
                    byShipmentId.put(s.getId(), s);
                    if (s.getOrder() != null && s.getOrder().getId() != null) {
                        byOrderId.putIfAbsent(s.getOrder().getId(), s);
                    }
                }
            }
            List<Long> unlinkedOrderIds = orders.stream()
                    .filter(o -> o.getId() != null && (o.getShipmentId() == null || !byShipmentId.containsKey(o.getShipmentId())))
                    .map(Order::getId)
                    .toList();
            if (!unlinkedOrderIds.isEmpty()) {
                for (Shipment s : shipmentRepository.findByOrganizationIdAndOrderIdIn(orgId, unlinkedOrderIds)) {
                    if (s.getOrder() != null && s.getOrder().getId() != null) {
                        byOrderId.putIfAbsent(s.getOrder().getId(), s);
                    }
                }
            }
        }
        List<OrderDto> content = orders.stream()
                .map(o -> {
                    Shipment linked = o.getShipmentId() != null ? byShipmentId.get(o.getShipmentId()) : null;
                    if (linked == null && o.getId() != null) {
                        linked = byOrderId.get(o.getId());
                    }
                    return toDto(o, linked);
                })
                .collect(Collectors.toList());
        return new PageResponse<>(content, page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages(), page.isLast());
    }
}
