package com.example.demo.service;

import com.example.demo.dto.OrderDto;
import com.example.demo.dto.OrderCreateRequest;
import com.example.demo.dto.OrderStatusUpdateRequest;
import com.example.demo.dto.PageResponse;
import com.example.demo.entity.Order;
import com.example.demo.entity.Order.Status;
import com.example.demo.repository.OrderRepository;
import com.example.demo.exception.ResourceNotFoundException;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.modelmapper.ModelMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final ModelMapper modelMapper;

    @Transactional(readOnly = true)
    public PageResponse<OrderDto> findAll(int page, int size, String sort, String dir) {
        Sort sortObj = Sort.by(Sort.Order.by(sort != null ? sort : "createdAt"));
        if ("desc".equalsIgnoreCase(dir)) {
            sortObj = sortObj.descending();
        }
        Pageable pageable = PageRequest.of(page, size, sortObj);
        Page<Order> orders = orderRepository.findAll(pageable);
        return mapPage(orders);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderDto> search(String keyword, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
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
        Status s = Status.valueOf(status.toUpperCase());
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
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
        return toDto(order);
    }

    @Transactional
    public OrderDto updateStatus(Long id, OrderStatusUpdateRequest request) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + id));
        order.setStatus(Status.valueOf(request.getStatus().toUpperCase()));
        order = orderRepository.save(order);
        return toDto(order);
    }

    @Transactional
    public void delete(Long id) {
        if (!orderRepository.existsById(id)) {
            throw new ResourceNotFoundException("Order not found: " + id);
        }
        orderRepository.deleteById(id);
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
