package com.example.demo.integration;

import com.example.demo.config.DataSeeder;
import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.Order;
import com.example.demo.entity.Shipment;
import com.example.demo.entity.User;
import com.example.demo.repository.DeliveryPartnerRepository;
import com.example.demo.repository.IdempotencyKeyRepository;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.repository.LocationRepository;
import com.example.demo.repository.OperationalAuditHistoryRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.security.AppSecurityProperties;
import com.example.demo.security.JwtUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderToDeliveryLifecycleIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private LocationRepository locationRepository;
    @Autowired private VehicleRepository vehicleRepository;
    @Autowired private DeliveryPartnerRepository deliveryPartnerRepository;
    @Autowired private InventoryItemRepository inventoryRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ShipmentRepository shipmentRepository;
    @Autowired private IdempotencyKeyRepository idempotencyKeyRepository;
    @Autowired private OperationalAuditHistoryRepository operationalAuditRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private ObjectProvider<InventoryItemRepository> inventoryRepoProvider;
    @Autowired private ObjectProvider<LocationRepository> locationRepoProvider;
    @Autowired private ObjectProvider<VehicleRepository> vehicleRepoProvider;
    @Autowired private ObjectProvider<DeliveryPartnerRepository> partnerRepoProvider;

    private String adminToken;
    private String operatorToken;
    private String customerToken;

    @BeforeEach
    void setUp() {
        cleanDatabase();

        User admin = new User("e2e-admin@virex.com", passwordEncoder.encode("Adm!nPass#2026!Strong"), User.Role.ADMIN);
        User operator = new User("e2e-op@virex.com", passwordEncoder.encode("Op3rPass#2026!Strong!"), User.Role.OPERATOR);
        User customer = new User("e2e-cust@virex.com", passwordEncoder.encode("CustPass#2026!Strong!"), User.Role.CUSTOMER);
        userRepository.save(admin);
        userRepository.save(operator);
        userRepository.save(customer);

        adminToken = jwtUtil.generateToken("e2e-admin@virex.com", "ADMIN");
        operatorToken = jwtUtil.generateToken("e2e-op@virex.com", "OPERATOR");
        customerToken = jwtUtil.generateToken("e2e-cust@virex.com", "CUSTOMER");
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
        vehicleRepository.deleteAll();
        deliveryPartnerRepository.deleteAll();
        locationRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void fullClosedLoopOrderToDeliveryAndCancellationFlow() throws Exception {
        // 1. Admin onboards hubs, vehicle, inventory SKU, and delivery partner
        String hubsJson = """
                [
                  {
                    "code": "MUM-HUB-01",
                    "name": "Mumbai Central Hub",
                    "city": "Mumbai",
                    "region": "Maharashtra",
                    "country": "IN",
                    "latitude": 19.0760,
                    "longitude": 72.8777,
                    "hubType": "DISTRIBUTION_CENTER"
                  },
                  {
                    "code": "DEL-HUB-01",
                    "name": "Delhi North Hub",
                    "city": "Delhi",
                    "region": "Delhi",
                    "country": "IN",
                    "latitude": 28.6139,
                    "longitude": 77.2090,
                    "hubType": "DISTRIBUTION_CENTER"
                  }
                ]
                """;
        mockMvc.perform(post("/api/admin/master-data/locations/import")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("Idempotency-Key", "lc-hubs-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(hubsJson))
                .andExpect(status().isOk());

        String vehicleJson = """
                [
                  {
                    "vehicleCode": "TRUCK-001",
                    "registrationNumber": "MH01AB1001",
                    "driverName": "Vikram Rao",
                    "vehicleClass": "HEAVY_TRUCK",
                    "capacityKg": 12000,
                    "homeHubCode": "MUM-HUB-01",
                    "phone": "+919820010001"
                  }
                ]
                """;
        mockMvc.perform(post("/api/admin/master-data/vehicles/import")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("Idempotency-Key", "lc-veh-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(vehicleJson))
                .andExpect(status().isOk());

        String invJson = """
                [
                  {
                    "sku": "SKU-IND-101",
                    "name": "Industrial IoT Telemetry Gateway",
                    "category": "ELECTRONICS",
                    "warehouseCode": "MUM-HUB-01",
                    "location": "Mumbai",
                    "unitPrice": 12500.00,
                    "currency": "INR",
                    "initialAvailableQty": 45
                  }
                ]
                """;
        mockMvc.perform(post("/api/admin/master-data/inventory/import")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("Idempotency-Key", "lc-inv-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invJson))
                .andExpect(status().isOk());

        String partnerJson = """
                {
                  "partnerCode": "PARTNER-BLUE",
                  "name": "BlueDart Express",
                  "serviceTier": "EXPRESS",
                  "contactEmail": "dispatch@bluedart.example.com"
                }
                """;
        MvcResult partnerRes = mockMvc.perform(post("/api/delivery-partners")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(partnerJson))
                .andExpect(status().isCreated())
                .andReturn();
        long partnerId = objectMapper.readTree(partnerRes.getResponse().getContentAsString()).get("id").asLong();

        // 2. Customer browses sanitized catalog & hubs (while still 403 on admin/inventory/partners endpoints)
        mockMvc.perform(get("/api/inventory").header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/delivery-partners").header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        MvcResult catalogRes = mockMvc.perform(get("/api/customer/catalog")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].sku").value("SKU-IND-101"))
                .andExpect(jsonPath("$[0].availableQuantity").value(45))
                .andReturn();
        long itemId = objectMapper.readTree(catalogRes.getResponse().getContentAsString()).get(0).get("id").asLong();

        mockMvc.perform(get("/api/customer/hubs").header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        // 3. Customer places catalog order for qty=5 to Delhi (reserves stock atomically)
        String custOrder1 = """
                {
                  "orderReference": "ORD-LC-001",
                  "customer": "Acme Buyer",
                  "location": "Delhi",
                  "destinationCity": "Delhi",
                  "inventoryItemId": %d,
                  "quantity": 5
                }
                """.formatted(itemId);
        MvcResult order1Res = mockMvc.perform(post("/api/customer/orders")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "lc-ord-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(custOrder1))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.itemSku").value("SKU-IND-101"))
                .andExpect(jsonPath("$.quantity").value(5))
                .andExpect(jsonPath("$.reservationState").value("RESERVED"))
                .andReturn();
        long order1Id = objectMapper.readTree(order1Res.getResponse().getContentAsString()).get("id").asLong();

        InventoryItem afterOrder1 = inventoryRepository.findById(itemId).orElseThrow();
        assertEquals(40, afterOrder1.getAvailableQuantity());
        assertEquals(5, afterOrder1.getReservedQuantity());

        // 4. Customer places a second order (qty=3) and cancels it with reason -> stock released
        String custOrder2 = """
                {
                  "orderReference": "ORD-LC-002",
                  "customer": "Acme Buyer",
                  "location": "Delhi",
                  "destinationCity": "Delhi",
                  "itemSku": "SKU-IND-101",
                  "quantity": 3
                }
                """;
        MvcResult order2Res = mockMvc.perform(post("/api/customer/orders")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "lc-ord-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(custOrder2))
                .andExpect(status().isCreated())
                .andReturn();
        long order2Id = objectMapper.readTree(order2Res.getResponse().getContentAsString()).get("id").asLong();
        assertEquals(37, inventoryRepository.findById(itemId).orElseThrow().getAvailableQuantity());

        mockMvc.perform(post("/api/customer/orders/" + order2Id + "/cancel")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "lc-cancel-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Schedule changed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelledByRole").value("CUSTOMER"))
                .andExpect(jsonPath("$.cancellationReason").value("Schedule changed"))
                .andExpect(jsonPath("$.reservationState").value("RELEASED"));

        InventoryItem afterCancel2 = inventoryRepository.findById(itemId).orElseThrow();
        assertEquals(40, afterCancel2.getAvailableQuantity());
        assertEquals(5, afterCancel2.getReservedQuantity());

        // 5. Operator dispatches Order 1 with TRUCK-001 and BlueDart Express
        String dispatchJson = """
                {
                  "vehicleCode": "TRUCK-001",
                  "deliveryPartnerId": %d,
                  "shipmentCode": "SHP-LC-001"
                }
                """.formatted(partnerId);
        MvcResult dispatchRes = mockMvc.perform(post("/api/orders/" + order1Id + "/dispatch")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "lc-disp-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dispatchJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_TRANSIT"))
                .andExpect(jsonPath("$.shipmentCode").value("SHP-LC-001"))
                .andExpect(jsonPath("$.deliveryPartnerName").value("BlueDart Express"))
                .andExpect(jsonPath("$.reservationState").value("COMMITTED"))
                .andReturn();

        JsonNode dispatchedNode = objectMapper.readTree(dispatchRes.getResponse().getContentAsString());
        String trackingToken = dispatchedNode.get("publicTrackingToken").asText();
        long shipmentId = dispatchedNode.get("shipmentId").asLong();
        assertNotNull(trackingToken);

        InventoryItem afterDispatch = inventoryRepository.findById(itemId).orElseThrow();
        assertEquals(40, afterDispatch.getAvailableQuantity());
        assertEquals(0, afterDispatch.getReservedQuantity());
        assertEquals(40, afterDispatch.getStock());

        mockMvc.perform(get("/api/public/tracking/" + trackingToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.originCity").value("Mumbai"))
                .andExpect(jsonPath("$.destinationCity").value("Delhi"))
                .andExpect(jsonPath("$.status").value("IN_TRANSIT"));

        // 6. Customer confirms delivery -> both Order and Shipment become DELIVERED
        mockMvc.perform(post("/api/customer/orders/" + order1Id + "/confirm-delivery")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "lc-confirm-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.shipmentStatus").value("DELIVERED"))
                .andExpect(jsonPath("$.shipmentProgress").value(100));

        Shipment deliveredShipment = shipmentRepository.findById(shipmentId).orElseThrow();
        assertEquals(Shipment.Status.DELIVERED, deliveredShipment.getStatus());
        assertEquals(100, deliveredShipment.getProgress());

        Order deliveredOrder = orderRepository.findById(order1Id).orElseThrow();
        assertEquals(Order.Status.DELIVERED, deliveredOrder.getStatus());

        // Cannot cancel once DELIVERED
        mockMvc.perform(post("/api/customer/orders/" + order1Id + "/cancel")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Too late\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void devDataSeederSeedsDemoCatalogHubsTrucksAndDeliveryPartnersIdempotently() {
        MockEnvironment devEnv = new MockEnvironment().withProperty("app.seed.admin-email", "dev-admin@virex.com");
        devEnv.setActiveProfiles("dev");

        DataSeeder devSeeder = new DataSeeder(
                userRepository,
                passwordEncoder,
                null,
                new AppSecurityProperties(),
                devEnv,
                inventoryRepoProvider,
                locationRepoProvider,
                vehicleRepoProvider,
                partnerRepoProvider
        );

        devSeeder.run();
        devSeeder.run(); // idempotent second execution

        assertEquals(4L, locationRepository.countByOrganizationId("DEFAULT"));
        assertEquals(2L, vehicleRepository.countByOrganizationId("DEFAULT"));
        assertEquals(2L, deliveryPartnerRepository.countByOrganizationId("DEFAULT"));
        assertEquals(3L, inventoryRepository.countByOrganizationId("DEFAULT"));
        assertTrue(inventoryRepository.existsBySkuAndOrganizationId("SKU-IND-101", "DEFAULT"));
        assertTrue(inventoryRepository.existsBySkuAndOrganizationId("SKU-CLD-204", "DEFAULT"));
        assertTrue(inventoryRepository.existsBySkuAndOrganizationId("SKU-PWR-309", "DEFAULT"));
    }
}
