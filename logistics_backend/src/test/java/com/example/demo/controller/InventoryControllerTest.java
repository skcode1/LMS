package com.example.demo.controller;

import com.example.demo.config.SecurityConfig;
import com.example.demo.dto.InventoryItemDto;
import com.example.demo.dto.InventoryItemCreateRequest;
import com.example.demo.dto.PageResponse;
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
import com.example.demo.service.InventoryService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import jakarta.persistence.EntityManagerFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(value = InventoryController.class,
    excludeAutoConfiguration = {
        org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration.class,
        org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration.class,
        org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration.class
    })
@ActiveProfiles("test")
@Import(SecurityConfig.class)
class InventoryControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @MockBean private InventoryService inventoryService;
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
    void listInventory_returnsPageForAdminAndDeniesCustomer() throws Exception {
        asAdmin("token-admin");
        InventoryItemDto dto = new InventoryItemDto();
        dto.setId(1L);
        dto.setSku("SKU-001");
        PageResponse<InventoryItemDto> page = new PageResponse<>();
        page.setContent(List.of(dto));
        when(inventoryService.findAll(any(Integer.class), any(Integer.class), any(String.class), any(String.class)))
            .thenReturn(page);

        mockMvc.perform(get("/api/inventory")
                .header("Authorization", "Bearer token-admin"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].sku").value("SKU-001"));

        asUser("token-user");
        mockMvc.perform(get("/api/inventory")
                .header("Authorization", "Bearer token-user"))
            .andExpect(status().isForbidden());
    }

    @Test
    void createInventory_success() throws Exception {
        asAdmin("token-admin");
        InventoryItemDto dto = new InventoryItemDto();
        dto.setId(1L);
        when(inventoryService.create(any(InventoryItemCreateRequest.class))).thenReturn(dto);
        InventoryItemCreateRequest req = new InventoryItemCreateRequest();
        req.setSku("SKU-001");
        req.setName("iPhone");
        req.setCategory("ELECTRONICS");
        req.setStock(100);
        req.setPrice(new BigDecimal("999.00"));
        req.setWarehouse("Chennai DC");
        req.setLocation("Zone A-1");

        mockMvc.perform(post("/api/inventory")
                .header("Authorization", "Bearer token-admin")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isOk());
    }

    @Test
    void createInventory_validationFailure() throws Exception {
        asAdmin("token-admin");
        InventoryItemCreateRequest req = new InventoryItemCreateRequest();
        mockMvc.perform(post("/api/inventory")
                .header("Authorization", "Bearer token-admin")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isBadRequest());
    }

    @Test
    void createInventory_withoutAuth_rejected() throws Exception {
        InventoryItemCreateRequest req = new InventoryItemCreateRequest();
        req.setSku("SKU-001");
        req.setName("iPhone");
        mockMvc.perform(post("/api/inventory")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isForbidden());
    }
}
