package com.example.demo.service;

import com.example.demo.dto.OrderCreateRequest;
import com.example.demo.dto.OrderDto;
import com.example.demo.dto.OrderStatusUpdateRequest;
import com.example.demo.dto.PageResponse;
import com.example.demo.entity.Order;
import com.example.demo.entity.Order.Status;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.repository.OrderRepository;
import com.example.demo.security.SortAllowListValidator;
import java.time.Instant;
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
public class OrderService {

    public static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "orderReference", "customer", "status", "dispatchDate", "createdAt", "updatedAt"
    );

    private final OrderRepository orderRepository;
    private final ModelMapper modelMapper;
    private OperationalAuditService operationalAuditService;

    @Autowired
    public OrderService(OrderRepository orderRepository, ModelMapper modelMapper) {
        this.orderRepository = orderRepository;
        this.modelMapper = modelMapper;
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
        Page<Order> orders = orderRepository.findAll(pageable);
        return mapPage(orders);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderDto> search(String keyword, int page, int size) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(page, cappedSize, Sort.by("createdAt").descending());
        Page<Order> orders = orderRepository.searchByKeyword(keyword, pageable);
        return mapPage(orders);
    }

    @Transactional(readOnly = true)
    public OrderDto findById(Long id) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + id));
        return toDto(order);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderDto> findByStatus(String status, int page, int size) {
        SortAllowListValidator.validatePageNumber(page);
        int cappedSize = SortAllowListValidator.capPageSize(size, SortAllowListValidator.DEFAULT_MAX_PAGE_SIZE);
        Status s = Status.valueOf(status.toUpperCase());
        Pageable pageable = PageRequest.of(page, cappedSize, Sort.by("createdAt").descending());
        Page<Order> orders = orderRepository.findByStatus(s, pageable);
        return mapPage(orders);
    }

    @Transactional
    public OrderDto create(OrderCreateRequest request) {
        if (orderRepository.existsByOrderReference(request.getOrderReference())) {
            throw new IllegalArgumentException("Order reference already exists: " + request.getOrderReference());
        }
        Order order = new Order(request.getOrderReference(), request.getCustomer(),
                request.getLocation(), request.getDispatchDate() != null ? request.getDispatchDate() : Instant.now());
        order.setStatus(Status.PENDING);
        order = orderRepository.save(order);

        recordAudit(
                String.valueOf(order.getId()),
                "CREATED",
                null,
                Map.of("orderReference", order.getOrderReference(), "status", order.getStatus().name()),
                "Order created: " + order.getOrderReference()
        );
        return toDto(order);
    }

    @Transactional
    public OrderDto updateStatus(Long id, OrderStatusUpdateRequest request) {
        Order order = orderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + id));
        Status previous = order.getStatus();
        Status next = Status.valueOf(request.getStatus().toUpperCase());
        order.setStatus(next);
        order = orderRepository.save(order);

        recordAudit(
                String.valueOf(order.getId()),
                next == Status.CANCELLED ? "CANCELLED" : "STATUS_CHANGED",
                Map.of("status", previous.name()),
                Map.of("status", next.name()),
                "Order " + order.getOrderReference() + " status changed from " + previous + " to " + next
        );
        return toDto(order);
    }

    @Transactional
    public void delete(Long id) {
        if (!orderRepository.existsById(id)) {
            throw new ResourceNotFoundException("Order not found: " + id);
        }
        orderRepository.deleteById(id);
    }

    private void recordAudit(String entityId, String action, Object previousState, Object newState, String summary) {
        if (operationalAuditService != null) {
            operationalAuditService.record("ORDER", entityId, action, previousState, newState, summary);
        }
    }

    private OrderDto toDto(Order order) {
        return modelMapper.map(order, OrderDto.class);
    }

    private PageResponse<OrderDto> mapPage(Page<Order> page) {
        List<OrderDto> content = page.getContent().stream()
                .map(this::toDto)
                .collect(Collectors.toList());
        return new PageResponse<>(content, page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages(), page.isLast());
    }
}
