package com.example.demo.controller;

import com.example.demo.config.SecurityConfig;
import com.example.demo.dto.OrderDto;
import com.example.demo.dto.OrderCreateRequest;
import com.example.demo.dto.PageResponse;
import com.example.demo.dto.OrderStatusUpdateRequest;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.repository.LocationRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.repository.TelemetryEventRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.security.CustomUserDetails;
import com.example.demo.security.JwtUtil;
import com.example.demo.security.UserDetailsServiceImpl;
import com.example.demo.entity.User;
import com.example.demo.service.OrderService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.data.redis.core.StringRedisTemplate;
import jakarta.persistence.EntityManagerFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(value = OrderController.class,
    excludeAutoConfiguration = {
        org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration.class,
        org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration.class,
        org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration.class
    })
@ActiveProfiles("test")
@Import(SecurityConfig.class)
class OrderControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @MockBean private OrderService orderService;
    @MockBean private JwtUtil jwtUtil;
    @MockBean private UserDetailsServiceImpl userDetailsService;
    @MockBean private UserRepository userRepository;
    @MockBean private ShipmentRepository shipmentRepository;
    @MockBean private OrderRepository orderRepository;
    @MockBean private InventoryItemRepository inventoryRepository;
    @MockBean private VehicleRepository vehicleRepository;
    @MockBean private LocationRepository locationRepository;
    @MockBean private TelemetryEventRepository telemetryRepository;
    @MockBean private StringRedisTemplate stringRedisTemplate;
    @MockBean private EntityManagerFactory entityManagerFactory;
    @MockBean private PlatformTransactionManager transactionManager;

    private void asAdmin(String token) {
        CustomUserDetails details = new CustomUserDetails(new User("admin@x.com", "pw", User.Role.ADMIN));
        when(jwtUtil.extractEmail(token)).thenReturn("admin@x.com");
        when(jwtUtil.isTokenExpired(token)).thenReturn(false);
        when(jwtUtil.validateToken(token, details)).thenReturn(true);
        when(userDetailsService.loadUserByUsername("admin@x.com")).thenReturn(details);
    }

    private void asUser(String token) {
        CustomUserDetails details = new CustomUserDetails(new User("user@x.com", "pw", User.Role.CUSTOMER));
        when(jwtUtil.extractEmail(token)).thenReturn("user@x.com");
        when(jwtUtil.isTokenExpired(token)).thenReturn(false);
        when(jwtUtil.validateToken(token, details)).thenReturn(true);
        when(userDetailsService.loadUserByUsername("user@x.com")).thenReturn(details);
    }

    @Test
    void listOrders_returnsPage() throws Exception {
        asUser("token-user");
        OrderDto dto = new OrderDto();
        dto.setId(1L);
        dto.setOrderReference("ORD-001");
        PageResponse<OrderDto> page = new PageResponse<>();
        page.setContent(List.of(dto));
        when(orderService.findAll(any(Integer.class), any(Integer.class), any(String.class), any(String.class)))
            .thenReturn(page);

        mockMvc.perform(get("/api/orders")
                .header("Authorization", "Bearer token-user"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].orderReference").value("ORD-001"));
    }

    @Test
    void createOrder_success() throws Exception {
        asAdmin("token-admin");
        OrderDto dto = new OrderDto();
        dto.setId(1L);
        when(orderService.create(any(OrderCreateRequest.class))).thenReturn(dto);
        OrderCreateRequest req = new OrderCreateRequest();
        req.setOrderReference("ORD-001");
        req.setCustomer("Amazon");
        req.setLocation("Chennai");
        req.setDispatchDate(Instant.now());

        mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer token-admin")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isOk());
    }

    @Test
    void createOrder_validationFailure() throws Exception {
        asAdmin("token-admin");
        OrderCreateRequest req = new OrderCreateRequest();
        mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer token-admin")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isBadRequest());
    }

    @Test
    void updateOrderStatus_notFound() throws Exception {
        asAdmin("token-admin");
        when(orderService.updateStatus(eq(99L), any(OrderStatusUpdateRequest.class)))
            .thenThrow(new com.example.demo.exception.ResourceNotFoundException("not found"));
        OrderStatusUpdateRequest req = new OrderStatusUpdateRequest();
        req.setStatus("DELIVERED");
        mockMvc.perform(patch("/api/orders/99/status")
                .header("Authorization", "Bearer token-admin")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isNotFound());
    }

    @Test
    void createOrder_withoutAuth_rejected() throws Exception {
        OrderCreateRequest req = new OrderCreateRequest();
        req.setOrderReference("ORD-001");
        req.setCustomer("Amazon");
        req.setLocation("Chennai");
        mockMvc.perform(post("/api/orders")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isForbidden());
    }
}
