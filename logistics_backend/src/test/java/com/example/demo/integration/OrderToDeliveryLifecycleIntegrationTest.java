package com.example.demo.integration;

import com.example.demo.config.DataSeeder;
import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.Order;
import com.example.demo.entity.Shipment;
import com.example.demo.entity.User;
import com.example.demo.entity.Vehicle;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
        long shipmentId = dispatchedNode.get("shipmentId").asLong();
        assertTrue(!dispatchedNode.has("publicTrackingToken") || dispatchedNode.get("publicTrackingToken").isNull());

        InventoryItem afterDispatch = inventoryRepository.findById(itemId).orElseThrow();
        assertEquals(40, afterDispatch.getAvailableQuantity());
        assertEquals(0, afterDispatch.getReservedQuantity());
        assertEquals(40, afterDispatch.getStock());

        mockMvc.perform(get("/api/shipments/" + shipmentId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.origin").value("Mumbai"))
                .andExpect(jsonPath("$.destination").value("Delhi"))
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

    @Test
    void phase2CatalogOrderMasterDataDispatchAndStrictCustomerShipmentStateMachine() throws Exception {
        // 1. Direct POST & DELETE endpoints on Locations, Vehicles, and Delivery Partners
        String hubJson = """
                {
                  "code": "BLR-HUB-01",
                  "name": "Bangalore Tech Hub",
                  "city": "Bangalore",
                  "region": "Karnataka",
                  "country": "IN",
                  "latitude": 12.9716,
                  "longitude": 77.5946,
                  "hubType": "WAREHOUSE"
                }
                """;
        MvcResult hubRes = mockMvc.perform(post("/api/locations")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(hubJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("BLR-HUB-01"))
                .andReturn();
        long hubId = objectMapper.readTree(hubRes.getResponse().getContentAsString()).get("id").asLong();

        String destHubJson = """
                {
                  "code": "MAA-HUB-01",
                  "name": "Chennai Port Terminal",
                  "city": "Chennai",
                  "region": "Tamil Nadu",
                  "country": "IN",
                  "latitude": 13.0827,
                  "longitude": 80.2707,
                  "hubType": "PORT"
                }
                """;
        mockMvc.perform(post("/api/locations")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(destHubJson))
                .andExpect(status().isCreated());

        // OPERATOR cannot create locations (ADMIN-only RBAC), but can create vehicles and partners
        mockMvc.perform(post("/api/locations")
                        .header("Authorization", "Bearer " + operatorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(hubJson))
                .andExpect(status().isForbidden());

        String vehicleJson = """
                {
                  "vehicleCode": "TRUCK-P2-01",
                  "registrationNumber": "KA01AB9988",
                  "driverName": "Kiran Patel",
                  "vehicleClass": "HEAVY_TRUCK",
                  "capacityKg": 15000,
                  "homeHubCode": "BLR-HUB-01",
                  "phone": "+919845099881"
                }
                """;
        MvcResult vehRes = mockMvc.perform(post("/api/vehicles")
                        .header("Authorization", "Bearer " + operatorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(vehicleJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.vehicleCode").value("TRUCK-P2-01"))
                .andReturn();
        long vehId = objectMapper.readTree(vehRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/delivery-partners")
                        .header("Authorization", "Bearer " + operatorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "partnerCode": "PARTNER-BLUE",
                                  "name": "BlueDart Express",
                                  "serviceTier": "EXPRESS"
                                }
                                """))
                .andExpect(status().isCreated());

        // Add catalog inventory item
        mockMvc.perform(post("/api/inventory")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "p2-inv-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sku": "SKU-PWR-309",
                                  "name": "Modular Lithium Micro-Grid Pack",
                                  "category": "ELECTRONICS",
                                  "stock": 18,
                                  "price": 42000.00,
                                  "warehouse": "Bangalore Tech Hub",
                                  "location": "Bangalore"
                                }
                                """))
                .andExpect(status().isOk());

        // Customer & Operator can read /api/customer/catalog with warehouseLocation, unitPrice, inStock
        mockMvc.perform(get("/api/customer/catalog").header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sku").value("SKU-PWR-309"))
                .andExpect(jsonPath("$[0].inStock").value(true))
                .andExpect(jsonPath("$[0].unitPrice").value(42000.0))
                .andExpect(jsonPath("$[0].warehouseLocation").value("Bangalore Tech Hub (Bangalore)"));
        mockMvc.perform(get("/api/customer/catalog").header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isOk());

        // 2. CustomerOrderRequest rejects insufficient stock with 409 Conflict
        mockMvc.perform(post("/api/customer/orders")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "itemSku": "SKU-PWR-309",
                                  "quantity": 99,
                                  "originHub": "BLR-HUB-01",
                                  "destinationCity": "Chennai",
                                  "recipientName": "Priya Nair",
                                  "recipientPhone": "+919840012345",
                                  "notes": "Gate 2 delivery"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        // Valid CustomerOrderRequest auto-generates ORD-... and atomically reserves stock
        MvcResult p2OrderRes = mockMvc.perform(post("/api/customer/orders")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "p2-ord-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "itemSku": "SKU-PWR-309",
                                  "quantity": 4,
                                  "originHub": "BLR-HUB-01",
                                  "destinationCity": "Chennai",
                                  "recipientName": "Priya Nair",
                                  "recipientPhone": "+919840012345",
                                  "notes": "Gate 2 delivery"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.originHub").value("BLR-HUB-01"))
                .andExpect(jsonPath("$.recipientName").value("Priya Nair"))
                .andExpect(jsonPath("$.reservationState").value("RESERVED"))
                .andReturn();
        long p2OrderId = objectMapper.readTree(p2OrderRes.getResponse().getContentAsString()).get("id").asLong();
        assertEquals(14, inventoryRepository.findFirstBySkuIgnoreCaseAndOrganizationId("SKU-PWR-309", "DEFAULT")
                .orElseThrow().getAvailableQuantity());

        // 3. Operator calls POST /api/shipments with orderId, vehicleCode, deliveryPartnerCode -> IN_TRANSIT + ON_ROUTE
        MvcResult p2ShpRes = mockMvc.perform(post("/api/shipments")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "p2-shp-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "shipmentCode": "SHP-P2-001",
                                  "origin": "Bangalore",
                                  "destination": "Chennai",
                                  "vehicleCode": "TRUCK-P2-01",
                                  "deliveryPartnerCode": "PARTNER-BLUE",
                                  "orderId": %d
                                }
                                """.formatted(p2OrderId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_TRANSIT"))
                .andExpect(jsonPath("$.deliveryPartnerCode").value("PARTNER-BLUE"))
                .andExpect(jsonPath("$.publicTrackingToken").doesNotExist())
                .andReturn();
        long p2ShpId = objectMapper.readTree(p2ShpRes.getResponse().getContentAsString()).get("id").asLong();

        assertEquals(Vehicle.Status.ON_ROUTE, vehicleRepository.findById(vehId).orElseThrow().getStatus());
        assertEquals(Order.Status.IN_TRANSIT, orderRepository.findById(p2OrderId).orElseThrow().getStatus());

        // 4. Strict Customer Shipment Status State Machine (PATCH /api/customer/shipments/{id}/status)
        // Customer CANNOT set operational transit states (IN_TRANSIT / DISPATCHED / AT_HUB -> 403 Forbidden)
        mockMvc.perform(patch("/api/customer/shipments/" + p2ShpId + "/status")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISPATCHED\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/customer/shipments/" + p2ShpId + "/status")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"AT_HUB\"}"))
                .andExpect(status().isForbidden());

        // Cancellation without 10+ char reason or itemConfirmation rejected with 400 Bad Request
        mockMvc.perform(patch("/api/customer/shipments/" + p2ShpId + "/status")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\",\"reason\":\"short\",\"itemConfirmation\":true}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/customer/shipments/" + p2ShpId + "/status")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\",\"reason\":\"Need to reschedule this dispatch\",\"itemConfirmation\":false}"))
                .andExpect(status().isBadRequest());

        // Valid cancellation -> CANCELLED on shipment & order, vehicle freed to AVAILABLE, committed stock restored!
        mockMvc.perform(patch("/api/customer/shipments/" + p2ShpId + "/status")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "p2-cust-cancel-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\",\"reason\":\"Facility maintenance window scheduled\",\"itemConfirmation\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertEquals(Vehicle.Status.AVAILABLE, vehicleRepository.findById(vehId).orElseThrow().getStatus());
        Order cancelledOrder = orderRepository.findById(p2OrderId).orElseThrow();
        assertEquals(Order.Status.CANCELLED, cancelledOrder.getStatus());
        assertEquals("Facility maintenance window scheduled", cancelledOrder.getCancellationReason());
        assertNotNull(cancelledOrder.getCancelledAt());
        assertEquals(18, inventoryRepository.findFirstBySkuIgnoreCaseAndOrganizationId("SKU-PWR-309", "DEFAULT")
                .orElseThrow().getAvailableQuantity());

        // Place another order -> dispatch -> Customer confirms delivery via PATCH /api/customer/shipments/{id}/status
        MvcResult p2Order2Res = mockMvc.perform(post("/api/customer/orders")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "p2-ord-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "itemSku": "SKU-PWR-309",
                                  "quantity": 2,
                                  "originHub": "BLR-HUB-01",
                                  "destinationCity": "Chennai",
                                  "recipientName": "Priya Nair"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        long p2Order2Id = objectMapper.readTree(p2Order2Res.getResponse().getContentAsString()).get("id").asLong();

        MvcResult p2Shp2Res = mockMvc.perform(post("/api/shipments")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "p2-shp-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "shipmentCode": "SHP-P2-002",
                                  "origin": "Bangalore",
                                  "destination": "Chennai",
                                  "vehicleCode": "TRUCK-P2-01",
                                  "orderId": %d
                                }
                                """.formatted(p2Order2Id)))
                .andExpect(status().isOk())
                .andReturn();
        long p2Shp2Id = objectMapper.readTree(p2Shp2Res.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(patch("/api/customer/shipments/" + p2Shp2Id + "/status")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "p2-cust-deliver-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.progress").value(100));

        assertEquals(Vehicle.Status.AVAILABLE, vehicleRepository.findById(vehId).orElseThrow().getStatus());
        assertEquals(Order.Status.DELIVERED, orderRepository.findById(p2Order2Id).orElseThrow().getStatus());

        // Cleanup via DELETE endpoints works cleanly
        shipmentRepository.deleteAll();
        mockMvc.perform(delete("/api/vehicles/" + vehId).header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/locations/" + hubId).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());
    }
}
