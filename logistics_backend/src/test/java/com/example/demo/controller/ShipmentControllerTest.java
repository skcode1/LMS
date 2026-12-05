package com.example.demo.controller;

import com.example.demo.config.SecurityConfig;
import com.example.demo.dto.EtaResult;
import com.example.demo.dto.PageResponse;
import com.example.demo.dto.ShipmentDto;
import com.example.demo.dto.ShipmentCreateRequest;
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
import com.example.demo.service.MonteCarloEtaService;
import com.example.demo.service.ShipmentService;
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

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(value = ShipmentController.class,
    excludeAutoConfiguration = {
        org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration.class,
        org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration.class,
        org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration.class
    })
@ActiveProfiles("test")
@Import(SecurityConfig.class)
class ShipmentControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @MockBean private ShipmentService shipmentService;
    @MockBean private MonteCarloEtaService monteCarloEtaService;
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

    private void asUser(String role, String token) {
        CustomUserDetails details = new CustomUserDetails(new User("user@x.com", "pw", User.Role.valueOf(role)));
        when(jwtUtil.extractEmail(token)).thenReturn("user@x.com");
        when(jwtUtil.isTokenExpired(token)).thenReturn(false);
        when(jwtUtil.validateToken(token, details)).thenReturn(true);
        when(userDetailsService.loadUserByUsername("user@x.com")).thenReturn(details);
    }

    private void asAdmin(String token) {
        CustomUserDetails details = new CustomUserDetails(new User("admin@x.com", "pw", User.Role.ADMIN));
        when(jwtUtil.extractEmail(token)).thenReturn("admin@x.com");
        when(jwtUtil.isTokenExpired(token)).thenReturn(false);
        when(jwtUtil.validateToken(token, details)).thenReturn(true);
        when(userDetailsService.loadUserByUsername("admin@x.com")).thenReturn(details);
    }

    @Test
    void listShipments_returnsPage() throws Exception {
        asUser("CUSTOMER", "token-user");
        ShipmentDto dto = new ShipmentDto();
        dto.setId(1L);
        dto.setShipmentCode("SHP-001");
        PageResponse<ShipmentDto> page = new PageResponse<>();
        page.setContent(List.of(dto));
        when(shipmentService.findAll(any(Integer.class), any(Integer.class), any(String.class), any(String.class)))
            .thenReturn(page);

        mockMvc.perform(get("/api/shipments")
                .header("Authorization", "Bearer token-user"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].shipmentCode").value("SHP-001"));
    }

    @Test
    void createShipment_success() throws Exception {
        asUser("ADMIN", "token-admin");
        ShipmentDto dto = new ShipmentDto();
        dto.setId(1L);
        dto.setShipmentCode("SHP-001");
        when(shipmentService.create(any(ShipmentCreateRequest.class))).thenReturn(dto);

        ShipmentCreateRequest req = new ShipmentCreateRequest();
        req.setShipmentCode("SHP-001");
        req.setOrigin("Delhi");
        req.setDestination("Mumbai");
        req.setVehicleCode("TRUCK-001");

        mockMvc.perform(post("/api/shipments")
                .header("Authorization", "Bearer token-admin")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isOk());
    }

    @Test
    void getShipment_notFound() throws Exception {
        asUser("CUSTOMER", "token-user");
        when(shipmentService.findById(99L))
            .thenThrow(new com.example.demo.exception.ResourceNotFoundException("not found"));
        mockMvc.perform(get("/api/shipments/99")
                .header("Authorization", "Bearer token-user"))
            .andExpect(status().isNotFound());
    }

    @Test
    void createShipment_validationFailure() throws Exception {
        asAdmin("token-admin");
        ShipmentCreateRequest req = new ShipmentCreateRequest();
        mockMvc.perform(post("/api/shipments")
                .header("Authorization", "Bearer token-admin")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isBadRequest());
    }

    @Test
    void getShipmentEta_returnsSimulatedResult() throws Exception {
        asUser("CUSTOMER", "token-user");
        EtaResult result = new EtaResult();
        result.setShipmentId(1L);
        result.setShipmentCode("SHP-001");
        result.setDistanceKm(350.0);
        result.setAverageSpeedKmh(55.0);
        result.setBaseTimeHours(6.36);
        result.setP50Hours(6.36);
        result.setP85Hours(7.6);
        result.setP95Hours(8.4);
        result.setSimulations(3000);
        result.setRoutingSource("OSRM");
        when(monteCarloEtaService.simulateForShipment(1L, null, null)).thenReturn(result);

        mockMvc.perform(get("/api/shipments/1/eta")
                .header("Authorization", "Bearer token-user"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.shipmentCode").value("SHP-001"))
            .andExpect(jsonPath("$.simulations").value(3000))
            .andExpect(jsonPath("$.routingSource").value("OSRM"));
    }
}
