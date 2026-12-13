package com.example.demo.integration;

import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.Location;
import com.example.demo.entity.OperationalAuditHistory;
import com.example.demo.entity.User;
import com.example.demo.repository.IdempotencyKeyRepository;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.repository.LocationRepository;
import com.example.demo.repository.OperationalAuditHistoryRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.security.JwtUtil;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProdEmptyDatabaseAndMasterDataImportIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private LocationRepository locationRepository;
    @Autowired private VehicleRepository vehicleRepository;
    @Autowired private InventoryItemRepository inventoryRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ShipmentRepository shipmentRepository;
    @Autowired private IdempotencyKeyRepository idempotencyKeyRepository;
    @Autowired private OperationalAuditHistoryRepository operationalAuditRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    private String adminToken;
    private String operatorToken;
    private String customerToken;

    @BeforeEach
    void setUp() {
        cleanDatabase();

        User admin = new User("md-admin@virex.com", passwordEncoder.encode("Adm!nPass#2026!Strong"), User.Role.ADMIN);
        User operator = new User("md-op@virex.com", passwordEncoder.encode("Op3rPass#2026!Strong!"), User.Role.OPERATOR);
        User customer = new User("md-cust@virex.com", passwordEncoder.encode("CustPass#2026!Strong!"), User.Role.CUSTOMER);
        userRepository.save(admin);
        userRepository.save(operator);
        userRepository.save(customer);

        adminToken = jwtUtil.generateToken("md-admin@virex.com", "ADMIN");
        operatorToken = jwtUtil.generateToken("md-op@virex.com", "OPERATOR");
        customerToken = jwtUtil.generateToken("md-cust@virex.com", "CUSTOMER");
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
        locationRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void pureFlywayMigrationsProduceZeroDemoRowsUnlessDevSeedIsExplicitlyConfigured() throws Exception {
        String prodUrl = "jdbc:h2:mem:flyway_prod_pure_check;DB_CLOSE_DELAY=-1";
        Flyway.configure()
                .dataSource(prodUrl, "sa", "")
                .locations("classpath:db/migration")
                .load()
                .migrate();

        try (Connection conn = DriverManager.getConnection(prodUrl, "sa", "");
             Statement stmt = conn.createStatement()) {
            assertEquals(0L, queryCount(stmt, "SELECT COUNT(*) FROM locations"));
            assertEquals(0L, queryCount(stmt, "SELECT COUNT(*) FROM vehicles"));
            assertEquals(0L, queryCount(stmt, "SELECT COUNT(*) FROM inventory_items"));
        }

        String devUrl = "jdbc:h2:mem:flyway_dev_seed_check;DB_CLOSE_DELAY=-1";
        Flyway.configure()
                .dataSource(devUrl, "sa", "")
                .locations("classpath:db/migration", "classpath:db/dev-seed")
                .load()
                .migrate();

        try (Connection conn = DriverManager.getConnection(devUrl, "sa", "");
             Statement stmt = conn.createStatement()) {
            assertTrue(queryCount(stmt, "SELECT COUNT(*) FROM locations WHERE created_by = 'DEV_FIXTURE'") >= 4);
            assertTrue(queryCount(stmt, "SELECT COUNT(*) FROM vehicles WHERE created_by = 'DEV_FIXTURE' AND phone IS NULL") >= 2);
            assertTrue(queryCount(stmt, "SELECT COUNT(*) FROM inventory_items WHERE created_by = 'DEV_FIXTURE'") >= 2);
        }
    }

    @Test
    void emptyDatabaseReturnsZeroedDashboardSummaryAndEmptyCollectionsWithoutErrors() throws Exception {
        mockMvc.perform(get("/api/dashboard/summary")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeShipments").value(0))
                .andExpect(jsonPath("$.deliveredShipments").value(0))
                .andExpect(jsonPath("$.totalOrders").value(0))
                .andExpect(jsonPath("$.totalInventorySkus").value(0))
                .andExpect(jsonPath("$.totalLocations").value(0))
                .andExpect(jsonPath("$.totalVehicles").value(0))
                .andExpect(jsonPath("$.masterDataInitialized").value(false));

        mockMvc.perform(get("/api/inventory")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/shipments")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/vehicles")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void masterDataImportPersistsRecordsEnforcesIdempotencyValidates422AndWritesAuditLogs() throws Exception {
        String locationsPayload = """
                [
                  {
                    "code": "MAA-DC-01",
                    "name": "Chennai Regional Hub",
                    "city": "Chennai",
                    "region": "Tamil Nadu",
                    "country": "IN",
                    "latitude": 13.0827,
                    "longitude": 80.2707,
                    "hubType": "DISTRIBUTION_CENTER"
                  }
                ]
                """;

        // CUSTOMER cannot import locations, vehicles, or inventory (403 Forbidden)
        mockMvc.perform(post("/api/admin/master-data/vehicles/import")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "veh-cust-forbidden")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[]"))
                .andExpect(status().isForbidden());

        // OPERATOR cannot import locations (ADMIN-only)
        mockMvc.perform(post("/api/admin/master-data/locations/import")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "loc-op-forbidden")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(locationsPayload))
                .andExpect(status().isForbidden());

        // ADMIN imports locations with Idempotency-Key
        mockMvc.perform(post("/api/admin/master-data/locations/import")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("Idempotency-Key", "loc-import-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(locationsPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entityType").value("LOCATIONS"))
                .andExpect(jsonPath("$.createdCount").value(1));

        // Duplicate Idempotency-Key replays without re-executing update
        mockMvc.perform(post("/api/admin/master-data/locations/import")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("Idempotency-Key", "loc-import-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(locationsPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdCount").value(1));

        // Upserting metadata with a new key increments @Version
        String locationsUpdatePayload = """
                [
                  {
                    "code": "MAA-DC-01",
                    "name": "Chennai Regional Hub v2",
                    "city": "Chennai",
                    "region": "Tamil Nadu",
                    "country": "IN",
                    "latitude": 13.0827,
                    "longitude": 80.2707,
                    "hubType": "PORT"
                  }
                ]
                """;
        mockMvc.perform(post("/api/admin/master-data/locations/import")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("Idempotency-Key", "loc-import-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(locationsUpdatePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").value(1));

        Location updatedLoc = locationRepository.findByCodeIgnoreCase("MAA-DC-01").orElseThrow();
        assertEquals(1L, updatedLoc.getVersion());
        assertEquals(Location.HubType.PORT, updatedLoc.getHubType());

        // Reject fictional / malformed vehicle phone number with 422 and atomic rollback
        String badVehiclePayload = """
                [
                  {
                    "vehicleCode": "TRK-GOOD-01",
                    "registrationNumber": "TN09AB1234",
                    "driverName": "Valid Driver",
                    "vehicleClass": "HEAVY_TRUCK",
                    "capacityKg": 12000,
                    "homeHubCode": "MAA-DC-01",
                    "phone": "+919840123456"
                  },
                  {
                    "vehicleCode": "TRK-BAD-02",
                    "registrationNumber": "TN09AB9999",
                    "driverName": "Fake Phone Driver",
                    "vehicleClass": "HEAVY_TRUCK",
                    "capacityKg": 12000,
                    "homeHubCode": "MAA-DC-01",
                    "phone": "+911234567890"
                  }
                ]
                """;
        mockMvc.perform(post("/api/admin/master-data/vehicles/import")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "veh-bad-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(badVehiclePayload))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("MASTER_DATA_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.rowErrors[0].row").value(2))
                .andExpect(jsonPath("$.rowErrors[0].field").value("phone"));
        assertEquals(0L, vehicleRepository.count(), "Atomic rollback must prevent TRK-GOOD-01 from persisting");

        // Import valid vehicle batch
        String validVehiclePayload = """
                [
                  {
                    "vehicleCode": "TRK-CHN-01",
                    "registrationNumber": "TN09AB4321",
                    "driverName": "Karthik Subramanian",
                    "vehicleClass": "HEAVY_TRUCK",
                    "capacityKg": 14000,
                    "homeHubCode": "MAA-DC-01",
                    "phone": "+919840123456"
                  }
                ]
                """;
        mockMvc.perform(post("/api/admin/master-data/vehicles/import")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "veh-good-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validVehiclePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdCount").value(1));

        // Reject invalid SKU format in inventory import with 422
        String badInventoryPayload = """
                [
                  {
                    "sku": "bad sku lowercase!",
                    "name": "Invalid Item",
                    "category": "ELECTRONICS",
                    "warehouseCode": "MAA-DC-01",
                    "unitPrice": 100.00,
                    "currency": "INR",
                    "initialAvailableQty": 10
                  }
                ]
                """;
        mockMvc.perform(post("/api/admin/master-data/inventory/import")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "inv-bad-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(badInventoryPayload))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.rowErrors[0].field").value("sku"));
        assertEquals(0L, inventoryRepository.count());

        // Import inventory via multipart CSV upload
        String csv = "sku,name,variant,brand,category,warehouseCode,location,unitPrice,currency,initialAvailableQty,reorderThreshold\n"
                + "SKU-ELX-1001,Industrial Scanner,Wi-Fi,Honeywell,ELECTRONICS,MAA-DC-01,Aisle A-04,18500.00,INR,120,20\n";
        MockMultipartFile csvFile = new MockMultipartFile(
                "file", "inventory.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/admin/master-data/inventory/import")
                        .file(csvFile)
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "inv-csv-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entityType").value("INVENTORY"))
                .andExpect(jsonPath("$.createdCount").value(1));

        InventoryItem savedItem = inventoryRepository.findAll().get(0);
        assertEquals("SKU-ELX-1001", savedItem.getSku());
        assertEquals(0, savedItem.getReservedQuantity());
        assertEquals(120, savedItem.getAvailableQuantity());

        // Verify OperationalAuditHistory captured all three master-data import actions
        List<OperationalAuditHistory> auditRows = operationalAuditRepository.findAll(PageRequest.of(0, 20)).getContent();
        List<String> actions = auditRows.stream().map(OperationalAuditHistory::getAction).toList();
        assertTrue(actions.contains("MASTER_DATA_LOCATIONS_IMPORTED"));
        assertTrue(actions.contains("MASTER_DATA_VEHICLES_IMPORTED"));
        assertTrue(actions.contains("MASTER_DATA_INVENTORY_IMPORTED"));

        mockMvc.perform(get("/api/dashboard/summary")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalLocations").value(1))
                .andExpect(jsonPath("$.totalVehicles").value(1))
                .andExpect(jsonPath("$.totalInventorySkus").value(1))
                .andExpect(jsonPath("$.masterDataInitialized").value(true));
    }

    @Test
    void adminImportsHubsAndFleetThenOperatorListsAndDispatchesAssignedAndUnassignedShipments() throws Exception {
        String hubsPayload = """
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
                        .header("Idempotency-Key", "e2e-hubs-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(hubsPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdCount").value(2));

        String fleetPayload = """
                [
                  {
                    "vehicleCode": "TRUCK-001",
                    "registrationNumber": "MH01AB1234",
                    "driverName": "Arjun Mehta",
                    "vehicleClass": "HEAVY_TRUCK",
                    "capacityKg": 12000,
                    "homeHubCode": "MUM-HUB-01",
                    "phone": "+919820011223",
                    "status": "AVAILABLE"
                  }
                ]
                """;
        mockMvc.perform(post("/api/admin/master-data/vehicles/import")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("Idempotency-Key", "e2e-veh-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(fleetPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdCount").value(1));

        // Operator reads GET /api/locations (no query param) and GET /api/vehicles
        mockMvc.perform(get("/api/locations")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        mockMvc.perform(get("/api/vehicles")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].vehicleCode").value("TRUCK-001"));

        // Operator dispatches assigned shipment SHP-127
        String assignedDispatch = """
                {
                  "shipmentCode": "SHP-127",
                  "origin": "Mumbai",
                  "destination": "Delhi",
                  "vehicleCode": "TRUCK-001"
                }
                """;
        mockMvc.perform(post("/api/shipments")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "e2e-shp-127")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assignedDispatch))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shipmentCode").value("SHP-127"))
                .andExpect(jsonPath("$.vehicleCode").value("TRUCK-001"));

        // Operator dispatches unassigned shipment SHP-128
        String unassignedDispatch = """
                {
                  "shipmentCode": "SHP-128",
                  "origin": "Mumbai",
                  "destination": "Delhi",
                  "vehicleCode": null
                }
                """;
        mockMvc.perform(post("/api/shipments")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("Idempotency-Key", "e2e-shp-128")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(unassignedDispatch))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shipmentCode").value("SHP-128"));
    }

    private long queryCount(Statement stmt, String sql) throws Exception {
        try (ResultSet rs = stmt.executeQuery(sql)) {
            assertTrue(rs.next());
            return rs.getLong(1);
        }
    }
}
