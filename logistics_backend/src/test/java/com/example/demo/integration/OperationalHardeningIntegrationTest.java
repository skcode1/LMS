package com.example.demo.integration;

import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.Order;
import com.example.demo.entity.Shipment;
import com.example.demo.entity.User;
import com.example.demo.entity.Vehicle;
import com.example.demo.repository.IdempotencyKeyRepository;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.repository.OperationalAuditHistoryRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.security.JwtUtil;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OperationalHardeningIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ShipmentRepository shipmentRepository;
    @Autowired private InventoryItemRepository inventoryRepository;
    @Autowired private VehicleRepository vehicleRepository;
    @Autowired private IdempotencyKeyRepository idempotencyKeyRepository;
    @Autowired private OperationalAuditHistoryRepository operationalAuditRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    private String operatorToken;
    private String customerToken;

    @BeforeEach
    void setUp() {
        operationalAuditRepository.deleteAll();
        idempotencyKeyRepository.deleteAll();
        shipmentRepository.deleteAll();
        orderRepository.deleteAll();
        inventoryRepository.deleteAll();
        vehicleRepository.deleteAll();
        userRepository.deleteAll();

        userRepository.save(new User("ops-guard@virex.com", passwordEncoder.encode("OpStrong#2026"), User.Role.OPERATOR));
        userRepository.save(new User("cust-guard@virex.com", passwordEncoder.encode("CustStrong#2026"), User.Role.CUSTOMER));
        operatorToken = jwtUtil.generateToken("ops-guard@virex.com", "OPERATOR");
        customerToken = jwtUtil.generateToken("cust-guard@virex.com", "CUSTOMER");

        vehicleRepository.save(new Vehicle("TRUCK-900", "Vikram Rao", "+91-9999900000"));
    }

    @Test
    void sortAllowListRejectsArbitraryAndNestedPropertiesWhileCappingPageSize() throws Exception {
        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + operatorToken)
                        .param("sort", "orderReference")
                        .param("dir", "asc")
                        .param("size", "1000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100));

        mockMvc.perform(get("/api/shipments")
                        .header("Authorization", "Bearer " + operatorToken)
                        .param("sort", "shipmentCode")
                        .param("dir", "asc"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/inventory")
                        .header("Authorization", "Bearer " + operatorToken)
                        .param("sort", "sku")
                        .param("dir", "asc"))
                .andExpect(status().isOk());

        // Arbitrary, disallowed, or nested JPA fields must return 400 Bad Request
        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + operatorToken)
                        .param("sort", "password,asc"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/shipments")
                        .header("Authorization", "Bearer " + operatorToken)
                        .param("sort", "vehicle.driverName,asc"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/inventory")
                        .header("Authorization", "Bearer " + operatorToken)
                        .param("sort", "unknownField")
                        .param("dir", "desc"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void idempotencyKeysReplayIdenticalRequestsAndRejectPayloadMismatch() throws Exception {
        String orderJson = "{\"orderReference\":\"ORD-IDEMP-100\",\"customer\":\"Acme\",\"location\":\"Chennai\"}";

        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "idem-order-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-Idempotent-Replayed"))
                .andExpect(jsonPath("$.orderReference").value("ORD-IDEMP-100"));

        // Replay with same key & payload returns cached response with replay header and no duplicate DB row
        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "idem-order-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.orderReference").value("ORD-IDEMP-100"));

        assertEquals(1L, orderRepository.count());

        // Same key with modified payload returns 422 Unprocessable Entity
        String differentOrderJson = "{\"orderReference\":\"ORD-IDEMP-200\",\"customer\":\"Acme\",\"location\":\"Delhi\"}";
        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "idem-order-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(differentOrderJson))
                .andExpect(status().isUnprocessableEntity());

        // Repeat for POST /api/shipments
        String shipmentJson = "{\"shipmentCode\":\"SHP-IDEMP-100\",\"origin\":\"Delhi\",\"destination\":\"Mumbai\",\"vehicleCode\":\"TRUCK-900\"}";
        mockMvc.perform(post("/api/shipments")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "idem-shp-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(shipmentJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shipmentCode").value("SHP-IDEMP-100"));

        mockMvc.perform(post("/api/shipments")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "idem-shp-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(shipmentJson))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Idempotent-Replayed", "true"));

        assertEquals(1L, shipmentRepository.count());
    }

    @Test
    void optimisticAndPessimisticLockingPreventLostUpdatesAndNegativeStock() throws Exception {
        InventoryItem item = inventoryRepository.save(new InventoryItem(
                "SKU-LOCK-1", "Industrial Sensor", InventoryItem.Category.ELECTRONICS,
                10, new BigDecimal("499.00"), "Chennai DC", "A-1"));

        // Detached stale copy triggers JPA @Version ObjectOptimisticLockingFailureException
        InventoryItem staleCopy = inventoryRepository.findById(item.getId()).orElseThrow();
        InventoryItem freshCopy = inventoryRepository.findById(item.getId()).orElseThrow();
        freshCopy.setStock(9);
        inventoryRepository.saveAndFlush(freshCopy);

        staleCopy.setStock(8);
        assertThrows(ObjectOptimisticLockingFailureException.class,
                () -> inventoryRepository.saveAndFlush(staleCopy));

        // Concurrent pessimistic stock deductions: 9 stock available, 4 threads each deduct 3 units -> only 3 succeed
        ExecutorService pool = Executors.newFixedThreadPool(4);
        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            tasks.add(() -> mockMvc.perform(patch("/api/inventory/" + item.getId() + "/deduct")
                            .header("Authorization", "Bearer " + operatorToken)
                            .param("quantity", "3"))
                    .andReturn()
                    .getResponse()
                    .getStatus());
        }
        List<Future<Integer>> futures = pool.invokeAll(tasks);
        pool.shutdown();

        long okCount = 0;
        for (Future<Integer> future : futures) {
            if (future.get() == 200) {
                okCount++;
            }
        }
        assertEquals(3L, okCount);
        InventoryItem finalState = inventoryRepository.findById(item.getId()).orElseThrow();
        assertEquals(0, finalState.getStock());
    }

    @Test
    void jpaAuditingAndOperationalHistoryRecordActorAndStateTransitions() throws Exception {
        String orderJson = "{\"orderReference\":\"ORD-AUDIT-1\",\"customer\":\"Virex Partner\",\"location\":\"Mumbai\"}";
        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + operatorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson))
                .andExpect(status().isOk());

        Order createdOrder = orderRepository.findAll().get(0);
        assertEquals("ops-guard@virex.com", createdOrder.getCreatedBy());
        assertEquals("ops-guard@virex.com", createdOrder.getUpdatedBy());
        assertNotNull(createdOrder.getCreatedAt());
        assertNotNull(createdOrder.getUpdatedAt());
        assertNotNull(createdOrder.getVersion());

        mockMvc.perform(patch("/api/orders/" + createdOrder.getId() + "/status")
                        .header("Authorization", "Bearer " + operatorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_TRANSIT\"}"))
                .andExpect(status().isOk());

        // CUSTOMER forbidden on operational audit history
        mockMvc.perform(get("/api/audit/operations")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        // Disallowed sort field rejected on operational audit history
        mockMvc.perform(get("/api/audit/operations")
                        .header("Authorization", "Bearer " + operatorToken)
                        .param("sort", "nonExistent"))
                .andExpect(status().isBadRequest());

        // OPERATOR retrieves recorded history entries
        mockMvc.perform(get("/api/audit/operations")
                        .header("Authorization", "Bearer " + operatorToken)
                        .param("entityType", "ORDER")
                        .param("entityId", String.valueOf(createdOrder.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(2)));
    }
}
