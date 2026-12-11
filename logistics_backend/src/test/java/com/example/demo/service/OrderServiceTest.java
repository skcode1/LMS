package com.example.demo.service;

import com.example.demo.dto.OrderDto;
import com.example.demo.dto.OrderCreateRequest;
import com.example.demo.dto.OrderStatusUpdateRequest;
import com.example.demo.dto.PageResponse;
import com.example.demo.entity.Order;
import com.example.demo.entity.Order.Status;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock private OrderRepository orderRepository;
    @Mock private ModelMapper modelMapper;
    @InjectMocks private OrderService orderService;

    private Order order;

    @BeforeEach
    void setUp() {
        order = new Order("ORD-001", "Amazon", "Chennai", Instant.now());
        order.setId(1L);
    }

    @Test
    void create_order_success() {
        OrderCreateRequest req = new OrderCreateRequest();
        req.setOrderReference("ORD-001");
        req.setCustomer("Amazon");
        req.setLocation("Chennai");
        req.setDispatchDate(Instant.now());

        when(orderRepository.existsByOrderReferenceAndOrganizationId("ORD-001", "DEFAULT")).thenReturn(false);
        when(orderRepository.save(any(Order.class))).thenReturn(order);
        when(modelMapper.map(order, OrderDto.class)).thenReturn(new OrderDto());

        OrderDto result = orderService.create(req);
        assertNotNull(result);
    }

    @Test
    void create_duplicate_throws() {
        OrderCreateRequest req = new OrderCreateRequest();
        req.setOrderReference("ORD-001");
        req.setCustomer("Amazon");
        req.setLocation("Chennai");
        when(orderRepository.existsByOrderReferenceAndOrganizationId("ORD-001", "DEFAULT")).thenReturn(true);
        assertThrows(IllegalArgumentException.class, () -> orderService.create(req));
    }

    @Test
    void updateStatus_success() {
        OrderStatusUpdateRequest req = new OrderStatusUpdateRequest();
        req.setStatus("DELIVERED");
        when(orderRepository.findByIdAndOrganizationIdForUpdate(1L, "DEFAULT")).thenReturn(Optional.of(order));
        when(orderRepository.save(any())).thenReturn(order);
        when(modelMapper.map(order, OrderDto.class)).thenReturn(new OrderDto());

        OrderDto result = orderService.updateStatus(1L, req);
        assertNotNull(result);
    }

    @Test
    void findById_notFound_throws() {
        when(orderRepository.findByIdAndOrganizationId(99L, "DEFAULT")).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> orderService.findById(99L));
    }

    @Test
    void findAll_returnsPage() {
        Page<Order> page = new PageImpl<>(List.of(order));
        when(orderRepository.findByOrganizationId(eq("DEFAULT"), any(Pageable.class))).thenReturn(page);
        when(modelMapper.map(order, OrderDto.class)).thenReturn(new OrderDto());

        PageResponse<OrderDto> result = orderService.findAll(0, 20, "createdAt", "desc");
        assertEquals(1, result.getContent().size());
    }
}
