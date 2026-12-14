package com.example.demo.integration;

import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.Order;
import com.example.demo.entity.OrderItem;
import com.example.demo.entity.Shipment;
import com.example.demo.entity.User;
import com.example.demo.repository.IdempotencyKeyRepository;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.repository.OperationalAuditHistoryRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.security.JwtUtil;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CustomerDashboardAnalyticsIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private InventoryItemRepository inventoryRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ShipmentRepository shipmentRepository;
    @Autowired private IdempotencyKeyRepository idempotencyKeyRepository;
    @Autowired private OperationalAuditHistoryRepository operationalAuditRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    private User customerA;
    private User customerB;
    private String customerAToken;
    private String customerBToken;
    private String operatorToken;

    @BeforeEach
    void setUp() {
        cleanDatabase();
        customerA = userRepository.save(
                new User("cust-a@virex.com", passwordEncoder.encode("CustPass#2026!Strong!"), User.Role.CUSTOMER));
        customerB = userRepository.save(
                new User("cust-b@virex.com", passwordEncoder.encode("CustPass#2026!Strong!"), User.Role.CUSTOMER));
        userRepository.save(
                new User("op-analytics@virex.com", passwordEncoder.encode("Op3rPass#2026!Strong!"), User.Role.OPERATOR));

        customerAToken = jwtUtil.generateToken("cust-a@virex.com", "CUSTOMER");
        customerBToken = jwtUtil.generateToken("cust-b@virex.com", "CUSTOMER");
        operatorToken = jwtUtil.generateToken("op-analytics@virex.com", "OPERATOR");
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
    void returnsZeroedEmptyStateAndRejectsNonCustomers() throws Exception {
        mockMvc.perform(get("/api/customer/dashboard/analytics"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/customer/dashboard/analytics")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/customer/dashboard/analytics")
                        .param("range", "6M")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.range").value("6M"))
                .andExpect(jsonPath("$.kpis.totalOrders").value(0))
                .andExpect(jsonPath("$.kpis.ordersDeltaPercent").value(nullValue()))
                .andExpect(jsonPath("$.kpis.totalSpendInr").value(0))
                .andExpect(jsonPath("$.kpis.spendDeltaPercent").value(nullValue()))
                .andExpect(jsonPath("$.kpis.fulfillmentRatePct").value(nullValue()))
                .andExpect(jsonPath("$.kpis.activeInTransitCount").value(0))
                .andExpect(jsonPath("$.kpis.avgDeliveryDays").value(nullValue()))
                .andExpect(jsonPath("$.statusBreakdown.total").value(0))
                .andExpect(jsonPath("$.statusBreakdown.deliveredCount").value(0))
                .andExpect(jsonPath("$.statusBreakdown.inProgressCount").value(0))
                .andExpect(jsonPath("$.statusBreakdown.cancelledOrRtoCount").value(0))
                .andExpect(jsonPath("$.monthlyActivity", hasSize(6)))
                .andExpect(jsonPath("$.deliverySpeedTiers.sameDayCount").value(0))
                .andExpect(jsonPath("$.deliverySpeedTiers.nextDayCount").value(0))
                .andExpect(jsonPath("$.deliverySpeedTiers.twoPlusDaysCount").value(0))
                .andExpect(jsonPath("$.corridorBreakdown", hasSize(0)));
    }

    @Test
    void aggregatesLiveOrdersShipmentsStockAndIsolatesCustomers() throws Exception {
        InventoryItem skuHub1 = new InventoryItem(
                "SKU-AN-01",
                "Telemetry Sensor",
                InventoryItem.Category.ELECTRONICS,
                30,
                new BigDecimal("1000.00"),
                "Mumbai Central Hub",
                "Mumbai");
        skuHub1.setWarehouseCode("MUM-HUB-01");
        skuHub1 = inventoryRepository.save(skuHub1);

        InventoryItem skuHub2 = new InventoryItem(
                "SKU-AN-02",
                "Cold Chain Box",
                InventoryItem.Category.ELECTRONICS,
                12,
                new BigDecimal("500.00"),
                "Delhi North Hub",
                "Delhi");
        skuHub2.setWarehouseCode("DEL-HUB-01");
        skuHub2 = inventoryRepository.save(skuHub2);

        Instant now = Instant.now();

        // 1. Delivered order (created ~6h ago -> same-day tier), qty=2 @ 1000 = 2000 INR
        Order deliveredOrder = new Order("ORD-AN-1", "Customer A", "Delhi", now.minus(6, ChronoUnit.HOURS));
        deliveredOrder.setOrganizationId("DEFAULT");
        deliveredOrder.setOwnerUserId(customerA.getId());
        deliveredOrder.setOriginHub("MUM-HUB-01");
        deliveredOrder.setDestinationCity("Delhi");
        deliveredOrder.setStatus(Order.Status.DELIVERED);
        deliveredOrder.setQuantity(2);
        deliveredOrder.addItem(new OrderItem(skuHub1, 2));
        deliveredOrder = orderRepository.save(deliveredOrder);

        Shipment deliveredShipment = new Shipment("SHP-AN-1", "Mumbai", "Delhi");
        deliveredShipment.setOrganizationId("DEFAULT");
        deliveredShipment.setOwnerUserId(customerA.getId());
        deliveredShipment.setOrder(deliveredOrder);
        deliveredShipment.setStatus(Shipment.Status.DELIVERED);
        deliveredShipment.setProgress(100);
        shipmentRepository.save(deliveredShipment);

        // 2. Active IN_TRANSIT order, qty=1 @ 500 = 500 INR
        Order transitOrder = new Order("ORD-AN-2", "Customer A", "Chennai", now.minus(2, ChronoUnit.HOURS));
        transitOrder.setOrganizationId("DEFAULT");
        transitOrder.setOwnerUserId(customerA.getId());
        transitOrder.setOriginHub("DEL-HUB-01");
        transitOrder.setDestinationCity("Chennai");
        transitOrder.setStatus(Order.Status.IN_TRANSIT);
        transitOrder.setQuantity(1);
        transitOrder.addItem(new OrderItem(skuHub2, 1));
        transitOrder = orderRepository.save(transitOrder);

        Shipment transitShipment = new Shipment("SHP-AN-2", "Delhi", "Chennai");
        transitShipment.setOrganizationId("DEFAULT");
        transitShipment.setOwnerUserId(customerA.getId());
        transitShipment.setOrder(transitOrder);
        transitShipment.setStatus(Shipment.Status.IN_TRANSIT);
        transitShipment.setProgress(40);
        shipmentRepository.save(transitShipment);

        // 3. Cancelled order (excluded from totalSpendInr, counted in resolved denominator)
        Order cancelledOrder = new Order("ORD-AN-3", "Customer A", "Delhi", now.minus(1, ChronoUnit.HOURS));
        cancelledOrder.setOrganizationId("DEFAULT");
        cancelledOrder.setOwnerUserId(customerA.getId());
        cancelledOrder.setOriginHub("MUM-HUB-01");
        cancelledOrder.setDestinationCity("Delhi");
        cancelledOrder.setStatus(Order.Status.CANCELLED);
        cancelledOrder.setQuantity(5);
        cancelledOrder.addItem(new OrderItem(skuHub1, 5));
        orderRepository.save(cancelledOrder);

        // 4. Customer B's separate order (must never appear in Customer A's analytics)
        Order otherCustOrder = new Order("ORD-OTHER-B", "Customer B", "Pune", now.minus(1, ChronoUnit.HOURS));
        otherCustOrder.setOrganizationId("DEFAULT");
        otherCustOrder.setOwnerUserId(customerB.getId());
        otherCustOrder.setOriginHub("BLR-HUB-99");
        otherCustOrder.setDestinationCity("Pune");
        otherCustOrder.setStatus(Order.Status.DELIVERED);
        otherCustOrder.setQuantity(10);
        otherCustOrder.addItem(new OrderItem(skuHub1, 10));
        orderRepository.save(otherCustOrder);

        // Customer A assertions: 3 total orders, spend = 2500 INR, resolved = 2 (1 delivered, 1 cancelled -> 50%)
        mockMvc.perform(get("/api/customer/dashboard/analytics")
                        .param("range", "30D")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.range").value("30D"))
                .andExpect(jsonPath("$.kpis.totalOrders").value(3))
                .andExpect(jsonPath("$.kpis.totalSpendInr").value(closeTo(2500.0, 0.01)))
                .andExpect(jsonPath("$.kpis.fulfillmentRatePct").value(closeTo(50.0, 0.1)))
                .andExpect(jsonPath("$.kpis.activeInTransitCount").value(1))
                .andExpect(jsonPath("$.kpis.avgDeliveryDays").isNumber())
                .andExpect(jsonPath("$.statusBreakdown.total").value(3))
                .andExpect(jsonPath("$.statusBreakdown.deliveredCount").value(1))
                .andExpect(jsonPath("$.statusBreakdown.inProgressCount").value(1))
                .andExpect(jsonPath("$.statusBreakdown.cancelledOrRtoCount").value(1))
                .andExpect(jsonPath("$.monthlyActivity", hasSize(6)))
                .andExpect(jsonPath("$.monthlyActivity[5].orderCount").value(3))
                .andExpect(jsonPath("$.monthlyActivity[5].deliveredCount").value(1))
                .andExpect(jsonPath("$.deliverySpeedTiers.sameDayCount").value(1))
                .andExpect(jsonPath("$.corridorBreakdown", hasSize(2)))
                .andExpect(jsonPath("$.corridorBreakdown[0].hubName").value("MUM-HUB-01"))
                .andExpect(jsonPath("$.corridorBreakdown[0].orderCount").value(2))
                .andExpect(jsonPath("$.corridorBreakdown[0].availableStockUnits").value(30))
                .andExpect(jsonPath("$.corridorBreakdown[1].hubName").value("DEL-HUB-01"))
                .andExpect(jsonPath("$.corridorBreakdown[1].orderCount").value(1))
                .andExpect(jsonPath("$.corridorBreakdown[1].activeCount").value(1))
                .andExpect(jsonPath("$.corridorBreakdown[1].availableStockUnits").value(12));

        // Customer B only sees their own 1 order in BLR-HUB-99
        mockMvc.perform(get("/api/customer/dashboard/analytics")
                        .param("range", "ALL")
                        .header("Authorization", "Bearer " + customerBToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kpis.totalOrders").value(1))
                .andExpect(jsonPath("$.corridorBreakdown", hasSize(1)))
                .andExpect(jsonPath("$.corridorBreakdown[0].hubName").value("BLR-HUB-99"));
    }
}
