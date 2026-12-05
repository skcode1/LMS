package com.example.demo.integration;

import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.OperationalAuditHistory;
import com.example.demo.entity.Order;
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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ConcurrencyControlIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private InventoryItemRepository inventoryRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ShipmentRepository shipmentRepository;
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

        userRepository.save(new User("ops-stress@virex.com", passwordEncoder.encode("OpStrong#2026"), User.Role.OPERATOR));
        userRepository.save(new User("cust-stress@virex.com", passwordEncoder.encode("CustStrong#2026"), User.Role.CUSTOMER));
        operatorToken = jwtUtil.generateToken("ops-stress@virex.com", "OPERATOR");
        customerToken = jwtUtil.generateToken("cust-stress@virex.com", "CUSTOMER");

        vehicleRepository.save(new Vehicle("TRUCK-CONC-1", "Ravi Sharma", "+91-9888877777"));
    }

    @Test
    void concurrentReservationsPreventOversellUnderContention() throws Exception {
        InventoryItem item = inventoryRepository.save(new InventoryItem(
                "SKU-STRESS-5", "Precision Valve", InventoryItem.Category.ELECTRONICS,
                5, new BigDecimal("199.00"), "Chennai DC", "Bay-1"));

        int threads = 20;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Callable<Integer>> tasks = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            final int idx = i;
            tasks.add(() -> {
                ready.countDown();
                start.await();
                String payload = String.format(
                        "{\"orderReference\":\"ORD-CONC-%02d\",\"customer\":\"Acme\",\"location\":\"Mumbai\","
                                + "\"inventoryItemId\":%d,\"quantity\":1}",
                        idx, item.getId());
                return mockMvc.perform(post("/api/orders")
                                .header("Authorization", "Bearer " + operatorToken)
                                .header("Idempotency-Key", "conc-key-" + idx)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(payload))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            });
        }

        List<Future<Integer>> futures = new ArrayList<>();
        for (Callable<Integer> task : tasks) {
            futures.add(pool.submit(task));
        }
        ready.await();
        start.countDown();

        int okCount = 0;
        int conflictCount = 0;
        for (Future<Integer> future : futures) {
            int code = future.get();
            if (code == 200 || code == 201) {
                okCount++;
            } else if (code == 409) {
                conflictCount++;
            } else {
                fail("Unexpected HTTP status during concurrent reservation: " + code);
            }
        }
        pool.shutdown();

        assertEquals(5, okCount, "Exactly 5 reservations must succeed");
        assertEquals(15, conflictCount, "Remaining 15 concurrent requests must fail with 409");

        InventoryItem updated = inventoryRepository.findById(item.getId()).orElseThrow();
        assertEquals(0, updated.getAvailableQuantity());
        assertEquals(5, updated.getReservedQuantity());
        assertEquals(5, updated.getStock());
        assertEquals(5L, orderRepository.count());

        List<OperationalAuditHistory> reservedAudits = operationalAuditRepository.findAll().stream()
                .filter(a -> "STOCK_RESERVED".equals(a.getAction()))
                .toList();
        assertEquals(5, reservedAudits.size(), "Exactly 5 STOCK_RESERVED audit logs expected");
    }

    @Test
    void optimisticVersionMismatchReturns409ConflictForInventoryAndShipments() throws Exception {
        InventoryItem item = inventoryRepository.save(new InventoryItem(
                "SKU-VER-1", "Controller Unit", InventoryItem.Category.ELECTRONICS,
                40, new BigDecimal("299.00"), "Delhi DC", "Rack-4"));
        Long v0 = item.getVersion();

        // First operator succeeds with v0 -> advances to v0+1
        mockMvc.perform(patch("/api/inventory/" + item.getId() + "/stock")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "ver-inv-1")
                        .param("stock", "80")
                        .param("version", String.valueOf(v0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableQuantity").value(80))
                .andExpect(jsonPath("$.version").value(v0 + 1));

        // Second operator holding stale v0 receives 409 CONCURRENT_MODIFICATION
        mockMvc.perform(patch("/api/inventory/" + item.getId() + "/stock")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "ver-inv-2")
                        .param("stock", "25")
                        .param("version", String.valueOf(v0)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"))
                .andExpect(jsonPath("$.currentVersion").value(v0 + 1));

        // Shipment optimistic locking over PUT /api/shipments/{id}
        String createShipment = "{\"shipmentCode\":\"SHP-VER-1\",\"origin\":\"Delhi\",\"destination\":\"Mumbai\",\"vehicleCode\":\"TRUCK-CONC-1\"}";
        MvcResult createResult = mockMvc.perform(post("/api/shipments")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "ver-shp-create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createShipment))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode createdJson = objectMapper.readTree(createResult.getResponse().getContentAsString());
        long shpId = createdJson.get("id").asLong();
        long shpVersion = createdJson.get("version").asLong();

        String updateOne = String.format("{\"progress\":50,\"status\":\"IN_TRANSIT\",\"version\":%d}", shpVersion);
        mockMvc.perform(put("/api/shipments/" + shpId)
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "ver-shp-upd-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateOne))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(shpVersion + 1));

        String staleUpdate = String.format("{\"progress\":90,\"status\":\"IN_TRANSIT\",\"version\":%d}", shpVersion);
        mockMvc.perform(put("/api/shipments/" + shpId)
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "ver-shp-upd-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(staleUpdate))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"))
                .andExpect(jsonPath("$.currentVersion").value(shpVersion + 1));
    }

    @Test
    void idempotencyReplaysWithoutDoubleDeductionRejectsMismatchAndTransitionsReservedStock() throws Exception {
        InventoryItem item = inventoryRepository.save(new InventoryItem(
                "SKU-IDEMP-10", "Barcode Scanner", InventoryItem.Category.ELECTRONICS,
                10, new BigDecimal("149.00"), "Bengaluru DC", "Zone-C"));

        String orderBody = String.format(
                "{\"orderReference\":\"ORD-IDEM-LIFE-1\",\"customer\":\"Apex\",\"location\":\"Chennai\","
                        + "\"items\":[{\"inventoryItemId\":%d,\"quantity\":3}]}",
                item.getId());

        // 1st call reserves 3 units
        MvcResult first = mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "idem-life-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationState").value("RESERVED"))
                .andReturn();
        long orderId = objectMapper.readTree(first.getResponse().getContentAsString()).get("id").asLong();

        // Exact replay returns stored response with X-Idempotent-Replay: true and no duplicate stock deduction
        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "idem-life-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Idempotent-Replay", "true"))
                .andExpect(jsonPath("$.id").value(orderId));

        InventoryItem afterReserve = inventoryRepository.findById(item.getId()).orElseThrow();
        assertEquals(7, afterReserve.getAvailableQuantity());
        assertEquals(3, afterReserve.getReservedQuantity());
        assertEquals(10, afterReserve.getStock());

        // Same key with modified quantity returns 422 IDEMPOTENCY_KEY_PAYLOAD_MISMATCH
        String mismatchBody = String.format(
                "{\"orderReference\":\"ORD-IDEM-LIFE-1\",\"customer\":\"Apex\",\"location\":\"Chennai\","
                        + "\"items\":[{\"inventoryItemId\":%d,\"quantity\":4}]}",
                item.getId());
        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "idem-life-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mismatchBody))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_PAYLOAD_MISMATCH"));

        // Cancel order releases reservation back to availableQuantity
        Order currentOrder = orderRepository.findById(orderId).orElseThrow();
        mockMvc.perform(patch("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "idem-cancel-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"status\":\"CANCELLED\",\"version\":%d}", currentOrder.getVersion())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationState").value("RELEASED"));

        InventoryItem afterCancel = inventoryRepository.findById(item.getId()).orElseThrow();
        assertEquals(10, afterCancel.getAvailableQuantity());
        assertEquals(0, afterCancel.getReservedQuantity());

        // Second order reserves 4 units, linked shipment delivers -> commits reservation cleanly
        String orderTwoBody = String.format(
                "{\"orderReference\":\"ORD-IDEM-LIFE-2\",\"customer\":\"Apex\",\"location\":\"Chennai\","
                        + "\"inventoryItemId\":%d,\"quantity\":4}",
                item.getId());
        MvcResult secondOrderRes = mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "idem-life-key-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderTwoBody))
                .andExpect(status().isOk())
                .andReturn();
        long orderTwoId = objectMapper.readTree(secondOrderRes.getResponse().getContentAsString()).get("id").asLong();

        String shpPayload = String.format(
                "{\"shipmentCode\":\"SHP-ORD-2\",\"origin\":\"Chennai\",\"destination\":\"Pune\","
                        + "\"vehicleCode\":\"TRUCK-CONC-1\",\"orderId\":%d}",
                orderTwoId);
        MvcResult shpRes = mockMvc.perform(post("/api/shipments")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "idem-shp-ord-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(shpPayload))
                .andExpect(status().isOk())
                .andReturn();
        long shpId = objectMapper.readTree(shpRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(patch("/api/shipments/" + shpId + "/progress")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "idem-shp-deliver-2")
                        .param("progress", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));

        InventoryItem afterCommit = inventoryRepository.findById(item.getId()).orElseThrow();
        assertEquals(6, afterCommit.getAvailableQuantity());
        assertEquals(0, afterCommit.getReservedQuantity());
        assertEquals(6, afterCommit.getStock());
    }

    @Test
    void multiItemOrderRollsBackAllReservationsOrdersAndAuditLogsWhenSecondSkuInsufficient() throws Exception {
        InventoryItem itemA = inventoryRepository.save(new InventoryItem(
                "SKU-ROLL-A", "Sensor A", InventoryItem.Category.ELECTRONICS,
                10, new BigDecimal("50.00"), "Chennai DC", "A-1"));
        InventoryItem itemB = inventoryRepository.save(new InventoryItem(
                "SKU-ROLL-B", "Sensor B", InventoryItem.Category.ELECTRONICS,
                2, new BigDecimal("75.00"), "Chennai DC", "B-1"));

        String multiItemOrder = String.format(
                "{\"orderReference\":\"ORD-ROLLBACK-1\",\"customer\":\"Delta\",\"location\":\"Hyderabad\","
                        + "\"items\":[{\"inventoryItemId\":%d,\"quantity\":4},{\"inventoryItemId\":%d,\"quantity\":5}]}",
                itemA.getId(), itemB.getId());

        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "idem-rollback-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(multiItemOrder))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        // Verify Item A was NOT decremented and Order + Audit rows were atomically rolled back
        InventoryItem afterA = inventoryRepository.findById(itemA.getId()).orElseThrow();
        InventoryItem afterB = inventoryRepository.findById(itemB.getId()).orElseThrow();
        assertEquals(10, afterA.getAvailableQuantity());
        assertEquals(0, afterA.getReservedQuantity());
        assertEquals(2, afterB.getAvailableQuantity());
        assertEquals(0, afterB.getReservedQuantity());
        assertEquals(0L, orderRepository.count());
        assertEquals(0L, operationalAuditRepository.count(),
                "Failed transaction must roll back STOCK_RESERVED and ORDER_CREATED audit rows");

        // Ensure aborted Idempotency-Key can be retried cleanly with valid quantity
        String validOrder = String.format(
                "{\"orderReference\":\"ORD-ROLLBACK-1\",\"customer\":\"Delta\",\"location\":\"Hyderabad\","
                        + "\"items\":[{\"inventoryItemId\":%d,\"quantity\":4},{\"inventoryItemId\":%d,\"quantity\":2}]}",
                itemA.getId(), itemB.getId());
        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "idem-rollback-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validOrder))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationState").value("RESERVED"));

        // Customer still denied on operational audit history
        mockMvc.perform(get("/api/audit/operations")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());
    }
}
