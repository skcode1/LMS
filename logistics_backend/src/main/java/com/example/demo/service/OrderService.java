package com.example.demo.service;

import com.example.demo.dto.OrderCreateRequest;
import com.example.demo.dto.OrderDto;
import com.example.demo.dto.OrderItemDto;
import com.example.demo.dto.OrderItemRequest;
import com.example.demo.dto.OrderStatusUpdateRequest;
import com.example.demo.dto.PageResponse;
import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.Order;
import com.example.demo.entity.Order.ReservationState;
import com.example.demo.entity.Order.Status;
import com.example.demo.entity.OrderItem;
import com.example.demo.exception.InvalidStateTransitionException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.exception.StaleStateConflictException;
import com.example.demo.repository.OrderRepository;
import com.example.demo.security.AuditHmacService;
import com.example.demo.security.CustomUserDetails;
import com.example.demo.security.SortAllowListValidator;
import com.example.demo.security.TenantContext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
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
public class OrderService {

    public static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "orderReference", "customer", "status", "dispatchDate", "createdAt", "updatedAt"
    );

    private static final Map<Status, Set<Status>> ALLOWED_ORDER_TRANSITIONS;

    static {
        Map<Status, Set<Status>> map = new EnumMap<>(Status.class);
        map.put(Status.PENDING, EnumSet.of(Status.PENDING, Status.CONFIRMED, Status.IN_TRANSIT, Status.DELIVERED, Status.CANCELLED));
        map.put(Status.CONFIRMED, EnumSet.of(Status.CONFIRMED, Status.IN_TRANSIT, Status.DELIVERED, Status.CANCELLED));
        map.put(Status.IN_TRANSIT, EnumSet.of(Status.IN_TRANSIT, Status.DELIVERED, Status.CANCELLED));
        map.put(Status.DELIVERED, EnumSet.of(Status.DELIVERED));
        map.put(Status.CANCELLED, EnumSet.of(Status.CANCELLED));
        ALLOWED_ORDER_TRANSITIONS = Map.copyOf(map);
    }

    private final OrderRepository orderRepository;
    private final ModelMapper modelMapper;
    private InventoryService inventoryService;
    private OperationalAuditService operationalAuditService;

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
        return toDto(order);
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

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderDto create(OrderCreateRequest request) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        CustomUserDetails currentUser = TenantContext.resolveCurrentUser();
        Long ownerUserId = currentUser != null ? currentUser.getId() : null;
        return createInternal(request, orgId, ownerUserId, true);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderDto createCustomerOrder(OrderCreateRequest request) {
        CustomUserDetails currentUser = TenantContext.resolveCurrentUser();
        if (currentUser == null || currentUser.getId() == null) {
            throw new IllegalArgumentException("Authenticated customer required");
        }
        return createInternal(request, TenantContext.DEFAULT_ORGANIZATION_ID, currentUser.getId(), false);
    }

    private OrderDto createInternal(OrderCreateRequest request,
                                    String orgId,
                                    Long ownerUserId,
                                    boolean allowInventoryReservation) {
        if (orderRepository.existsByOrderReferenceAndOrganizationId(request.getOrderReference(), orgId)) {
            throw new IllegalArgumentException("Order reference already exists: " + request.getOrderReference());
        }
        Order order = new Order(request.getOrderReference(), request.getCustomer(),
                request.getLocation(), request.getDispatchDate() != null ? request.getDispatchDate() : Instant.now());
        order.setOrganizationId(orgId);
        order.setOwnerUserId(ownerUserId);
        order.setStatus(Status.PENDING);

        List<OrderItemRequest> requestedItems = allowInventoryReservation
                ? normalizeOrderItems(request)
                : List.of();
        if (!requestedItems.isEmpty()) {
            if (inventoryService == null) {
                throw new IllegalStateException("InventoryService unavailable for stock reservation");
            }
            Map<Long, InventoryItem> reservedItems = inventoryService.reserveStockBatch(
                    requestedItems, order.getOrderReference());

            int totalQty = 0;
            for (OrderItemRequest itemReq : requestedItems) {
                InventoryItem invItem = reservedItems.get(itemReq.getInventoryItemId());
                order.addItem(new OrderItem(invItem, itemReq.getQuantity()));
                totalQty += itemReq.getQuantity();
            }
            if (requestedItems.size() == 1) {
                order.setInventoryItemId(requestedItems.get(0).getInventoryItemId());
            }
            order.setQuantity(totalQty);
            order.setReservationState(ReservationState.RESERVED);
        } else {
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
        return toDto(order);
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
        Status next = Status.valueOf(request.getStatus().toUpperCase());
        assertValidOrderTransition(previous, next);

        applyReservationTransitionOnOrderStatus(order, next);
        order.setStatus(next);
        order = orderRepository.save(order);
        orderRepository.flush();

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
        return toDto(order);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void commitReservationForOrder(Order lockedOrder, String referenceCode) {
        if (lockedOrder == null || lockedOrder.getReservationState() != ReservationState.RESERVED) {
            return;
        }
        Map<Long, Integer> itemQuantities = extractItemQuantities(lockedOrder);
        if (!itemQuantities.isEmpty() && inventoryService != null) {
            inventoryService.commitReservedBatch(itemQuantities, referenceCode);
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
            inventoryService.releaseReservedBatch(itemQuantities, referenceCode);
        }
        lockedOrder.setReservationState(ReservationState.RELEASED);
        orderRepository.save(lockedOrder);
        orderRepository.flush();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(Long id) {
        delete(id, null);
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
        if (order.getStatus() == Status.IN_TRANSIT || order.getStatus() == Status.DELIVERED) {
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
        if (order.getReservationState() != ReservationState.RESERVED || inventoryService == null) {
            return;
        }
        Map<Long, Integer> itemQuantities = extractItemQuantities(order);
        if (nextStatus == Status.CANCELLED) {
            if (!itemQuantities.isEmpty()) {
                inventoryService.releaseReservedBatch(itemQuantities, order.getOrderReference());
            }
            order.setReservationState(ReservationState.RELEASED);
        } else if (nextStatus == Status.IN_TRANSIT || nextStatus == Status.DELIVERED) {
            if (!itemQuantities.isEmpty()) {
                inventoryService.commitReservedBatch(itemQuantities, order.getOrderReference());
            }
            order.setReservationState(ReservationState.COMMITTED);
        }
    }

    private List<OrderItemRequest> normalizeOrderItems(OrderCreateRequest request) {
        List<OrderItemRequest> normalized = new ArrayList<>();
        if (request.getItems() != null) {
            normalized.addAll(request.getItems());
        }
        if (request.getInventoryItemId() != null) {
            int qty = request.getQuantity() != null ? request.getQuantity() : 1;
            normalized.add(new OrderItemRequest(request.getInventoryItemId(), qty));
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

    private OrderDto toDto(Order order) {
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
        return dto;
    }

    private PageResponse<OrderDto> mapPage(Page<Order> page) {
        List<OrderDto> content = page.getContent().stream()
                .map(this::toDto)
                .collect(Collectors.toList());
        return new PageResponse<>(content, page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages(), page.isLast());
    }
}
