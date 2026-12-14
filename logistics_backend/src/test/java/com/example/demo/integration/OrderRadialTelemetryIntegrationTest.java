package com.example.demo.integration;

import com.example.demo.entity.Order;
import com.example.demo.entity.User;
import com.example.demo.repository.IdempotencyKeyRepository;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.repository.OperationalAuditHistoryRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.security.JwtUtil;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.closeTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderRadialTelemetryIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ShipmentRepository shipmentRepository;
    @Autowired private InventoryItemRepository inventoryRepository;
    @Autowired private IdempotencyKeyRepository idempotencyKeyRepository;
    @Autowired private OperationalAuditHistoryRepository operationalAuditRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    private User customerA;
    private User customerB;
    private String adminToken;
    private String operatorToken;
    private String customerAToken;

    @BeforeEach
    void setUp() {
        cleanDatabase();
        userRepository.save(new User("rad-admin@virex.com", passwordEncoder.encode("Adm!nPass#2026!Strong"), User.Role.ADMIN));
        userRepository.save(new User("rad-op@virex.com", passwordEncoder.encode("Op3rPass#2026!Strong!"), User.Role.OPERATOR));
        customerA = userRepository.save(
                new User("rad-custa@virex.com", passwordEncoder.encode("CustPass#2026!Strong!"), User.Role.CUSTOMER));
        customerB = userRepository.save(
                new User("rad-custb@virex.com", passwordEncoder.encode("CustPass#2026!Strong!"), User.Role.CUSTOMER));

        adminToken = jwtUtil.generateToken("rad-admin@virex.com", "ADMIN");
        operatorToken = jwtUtil.generateToken("rad-op@virex.com", "OPERATOR");
        customerAToken = jwtUtil.generateToken("rad-custa@virex.com", "CUSTOMER");
    }

    @AfterEach
    void tearDown() {
        cleanDatabase();
    }

    private void cleanDatabase() {
        operationalAuditRepository.deleteAll();
        idempotencyKeyRepository.deleteAll();
        shipmentRepository.deleteAll();
        orderRepository.deleteAll();
        inventoryRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void returnsZeroedTelemetryWhenEmptyAndEnforcesRoleBoundaries() throws Exception {
        mockMvc.perform(get("/api/orders/telemetry")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/customer/orders/telemetry")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/customer/orders/telemetry")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOrders").value(0))
                .andExpect(jsonPath("$.deliveredPct").value(0.0))
                .andExpect(jsonPath("$.fulfillmentCompletionRate").value(0.0))
                .andExpect(jsonPath("$.activeReserveUnits").value(0));

        mockMvc.perform(get("/api/orders/telemetry")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOrders").value(0))
                .andExpect(jsonPath("$.activeReserveUnits").value(0));
    }

    @Test
    void aggregatesCountsPercentagesAndIsolatesCustomerVsOrganizationTelemetry() throws Exception {
        Instant now = Instant.now();

        Order cA1 = new Order("ORD-RAD-1", "Cust A", "Delhi", now);
        cA1.setOrganizationId("DEFAULT");
        cA1.setOwnerUserId(customerA.getId());
        cA1.setStatus(Order.Status.DELIVERED);
        cA1.setQuantity(4);
        orderRepository.save(cA1);

        Order cA2 = new Order("ORD-RAD-2", "Cust A", "Mumbai", now);
        cA2.setOrganizationId("DEFAULT");
        cA2.setOwnerUserId(customerA.getId());
        cA2.setStatus(Order.Status.IN_TRANSIT);
        cA2.setQuantity(3);
        orderRepository.save(cA2);

        Order cA3 = new Order("ORD-RAD-3", "Cust A", "Pune", now);
        cA3.setOrganizationId("DEFAULT");
        cA3.setOwnerUserId(customerA.getId());
        cA3.setStatus(Order.Status.PENDING);
        cA3.setQuantity(2);
        orderRepository.save(cA3);

        Order cA4 = new Order("ORD-RAD-4", "Cust A", "Chennai", now);
        cA4.setOrganizationId("DEFAULT");
        cA4.setOwnerUserId(customerA.getId());
        cA4.setStatus(Order.Status.RTO_REQUESTED);
        cA4.setQuantity(5);
        orderRepository.save(cA4);

        // Customer B order in same org (should show in /api/orders/telemetry but NOT in Customer A's telemetry)
        Order cB1 = new Order("ORD-RAD-5", "Cust B", "Kolkata", now);
        cB1.setOrganizationId("DEFAULT");
        cB1.setOwnerUserId(customerB.getId());
        cB1.setStatus(Order.Status.CANCELLED);
        cB1.setQuantity(7);
        orderRepository.save(cB1);

        // Customer A sees 4 orders (25% each), completion = 1 / (1 + 1) = 50.0%, activeReserveUnits = 3 + 2 = 5
        mockMvc.perform(get("/api/customer/orders/telemetry")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOrders").value(4))
                .andExpect(jsonPath("$.deliveredCount").value(1))
                .andExpect(jsonPath("$.deliveredPct").value(closeTo(25.0, 0.1)))
                .andExpect(jsonPath("$.inTransitCount").value(1))
                .andExpect(jsonPath("$.pendingCount").value(1))
                .andExpect(jsonPath("$.rtoOrCancelledCount").value(1))
                .andExpect(jsonPath("$.fulfillmentCompletionRate").value(closeTo(50.0, 0.1)))
                .andExpect(jsonPath("$.activeReserveUnits").value(5));

        // Operator / Admin sees org-wide 5 orders (delivered=1, inTransit=1, pending=1, rtoOrCancelled=2),
        // completion = 1 / (1 + 2) = 33.3%
        mockMvc.perform(get("/api/orders/telemetry")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOrders").value(5))
                .andExpect(jsonPath("$.deliveredCount").value(1))
                .andExpect(jsonPath("$.deliveredPct").value(closeTo(20.0, 0.1)))
                .andExpect(jsonPath("$.inTransitCount").value(1))
                .andExpect(jsonPath("$.pendingCount").value(1))
                .andExpect(jsonPath("$.rtoOrCancelledCount").value(2))
                .andExpect(jsonPath("$.rtoOrCancelledPct").value(closeTo(40.0, 0.1)))
                .andExpect(jsonPath("$.fulfillmentCompletionRate").value(closeTo(33.3, 0.1)))
                .andExpect(jsonPath("$.activeReserveUnits").value(5));
    }
}
