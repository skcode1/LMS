package com.example.demo.integration;

import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.Order;
import com.example.demo.entity.Organization;
import com.example.demo.entity.Shipment;
import com.example.demo.entity.User;
import com.example.demo.entity.Vehicle;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.OrganizationRepository;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.security.JwtUtil;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class TenantIsolationIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private InventoryItemRepository inventoryRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ShipmentRepository shipmentRepository;
    @Autowired private VehicleRepository vehicleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    @Test
    void tenantUsersCannotReadOrMutateAnotherOrganizationsResources() throws Exception {
        organizationRepository.saveAndFlush(new Organization("ACME", "Acme Freight Ltd"));
        organizationRepository.saveAndFlush(new Organization("GLOBEX", "Globex Logistics"));

        User acmeOp = new User("op@acme.test", passwordEncoder.encode("StrongPass!2026#"), User.Role.OPERATOR);
        acmeOp.setOrganizationId("ACME");
        userRepository.saveAndFlush(acmeOp);

        User globexAdmin = new User("admin@globex.test", passwordEncoder.encode("StrongPass!2026#"), User.Role.ADMIN);
        globexAdmin.setOrganizationId("GLOBEX");
        userRepository.saveAndFlush(globexAdmin);

        InventoryItem acmeItem = new InventoryItem(
                "ACME-SKU-1", "Valve", InventoryItem.Category.ELECTRONICS, 25,
                new BigDecimal("19.99"), "Acme Hub", "A-1");
        acmeItem.setOrganizationId("ACME");
        acmeItem = inventoryRepository.saveAndFlush(acmeItem);

        Order acmeOrder = new Order("ACME-ORD-1", "Acme Buyer", "Austin", Instant.now());
        acmeOrder.setOrganizationId("ACME");
        acmeOrder = orderRepository.saveAndFlush(acmeOrder);

        Vehicle acmeVehicle = new Vehicle("ACME-TRK-1", "Driver One", null);
        acmeVehicle.setOrganizationId("ACME");
        acmeVehicle = vehicleRepository.saveAndFlush(acmeVehicle);

        String acmeToken = jwtUtil.generateToken(
                acmeOp.getEmail(), acmeOp.getRole().name(), acmeOp.getTokenVersion(), false, "ACME");
        String globexToken = jwtUtil.generateToken(
                globexAdmin.getEmail(), globexAdmin.getRole().name(), globexAdmin.getTokenVersion(), false, "GLOBEX");

        // Owner org can read its order & inventory
        mockMvc.perform(get("/api/orders/" + acmeOrder.getId())
                        .header("Authorization", "Bearer " + acmeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderReference").value("ACME-ORD-1"));

        // Different org gets 404 (filtered at repository query layer)
        mockMvc.perform(get("/api/orders/" + acmeOrder.getId())
                        .header("Authorization", "Bearer " + globexToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/inventory/" + acmeItem.getId())
                        .header("Authorization", "Bearer " + globexToken))
                .andExpect(status().isNotFound());

        // Cross-org shipment referencing ACME vehicle or order is blocked
        String crossOrgShipmentJson = """
                {
                  "shipmentCode": "GLB-SHP-99",
                  "origin": "NYC",
                  "destination": "BOS",
                  "vehicleCode": "ACME-TRK-1"
                }
                """;
        mockMvc.perform(post("/api/shipments")
                        .header("Authorization", "Bearer " + globexToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(crossOrgShipmentJson))
                .andExpect(status().isNotFound());

        // Cross-org admin user provisioning is denied with 403
        String crossOrgUserJson = """
                {
                  "email": "intruder@acme.test",
                  "password": "Strong!Password#2026",
                  "role": "OPERATOR",
                  "organizationId": "ACME"
                }
                """;
        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + globexToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(crossOrgUserJson))
                .andExpect(status().isForbidden());

        // Same orderReference and SKU in GLOBEX no longer collide with ACME (composite tenant uniqueness)
        InventoryItem globexItem = new InventoryItem(
                "ACME-SKU-1", "Globex Valve", InventoryItem.Category.ELECTRONICS, 10,
                new BigDecimal("19.99"), "Globex Hub", "B-1");
        globexItem.setOrganizationId("GLOBEX");
        inventoryRepository.saveAndFlush(globexItem);

        // Customer BOLA isolation + public tracking endpoint (no driver PII leaked)
        User custA = new User("custA@acme.test", passwordEncoder.encode("StrongPass!2026#"), User.Role.CUSTOMER);
        custA.setOrganizationId("ACME");
        custA = userRepository.saveAndFlush(custA);

        User custB = new User("custB@acme.test", passwordEncoder.encode("StrongPass!2026#"), User.Role.CUSTOMER);
        custB.setOrganizationId("ACME");
        custB = userRepository.saveAndFlush(custB);

        Order custAOrder = new Order("CUSTA-ORD-1", "Customer A", "Austin", Instant.now());
        custAOrder.setOrganizationId("ACME");
        custAOrder.setOwnerUserId(custA.getId());
        custAOrder = orderRepository.saveAndFlush(custAOrder);

        Shipment custAShipment = new Shipment("CUSTA-SHP-1", "Austin", "Dallas");
        custAShipment.setOrganizationId("ACME");
        custAShipment.setOwnerUserId(custA.getId());
        custAShipment.setVehicle(acmeVehicle);
        custAShipment = shipmentRepository.saveAndFlush(custAShipment);

        String custAToken = jwtUtil.generateToken(
                custA.getEmail(), custA.getRole().name(), custA.getTokenVersion(), false, "ACME");
        String custBToken = jwtUtil.generateToken(
                custB.getEmail(), custB.getRole().name(), custB.getTokenVersion(), false, "ACME");

        // Customer B cannot read Customer A's order or shipment, nor operational/admin endpoints
        mockMvc.perform(get("/api/orders/" + custAOrder.getId())
                        .header("Authorization", "Bearer " + custBToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/shipments/" + custAShipment.getId())
                        .header("Authorization", "Bearer " + custBToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/vehicles")
                        .header("Authorization", "Bearer " + custBToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/inventory")
                        .header("Authorization", "Bearer " + custBToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/locations/all")
                        .header("Authorization", "Bearer " + custBToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/dashboard/kpis")
                        .header("Authorization", "Bearer " + custBToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/dashboard/summary")
                        .header("Authorization", "Bearer " + custBToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/dashboard/events")
                        .header("Authorization", "Bearer " + custBToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/audit-logs")
                        .header("Authorization", "Bearer " + custBToken))
                .andExpect(status().isForbidden());

        // Customer self-service order placement locks ownerUserId and organizationId to DEFAULT
        String customerOrderJson = """
                {
                  "orderReference": "CUSTB-SELF-1",
                  "customer": "Customer B",
                  "location": "Houston",
                  "ownerUserId": 999999,
                  "organizationId": "GLOBEX"
                }
                """;
        mockMvc.perform(post("/api/customer/orders")
                        .header("Authorization", "Bearer " + custBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(customerOrderJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderReference").value("CUSTB-SELF-1"));

        Order persistedSelfOrder = orderRepository.findByOrderReferenceAndOrganizationId("CUSTB-SELF-1", "DEFAULT")
                .orElseThrow();
        org.assertj.core.api.Assertions.assertThat(persistedSelfOrder.getOwnerUserId()).isEqualTo(custB.getId());
        org.assertj.core.api.Assertions.assertThat(persistedSelfOrder.getOrganizationId()).isEqualTo("DEFAULT");

        // Customer A can read own shipment, with driverName & vehicleCode scrubbed
        mockMvc.perform(get("/api/shipments/" + custAShipment.getId())
                        .header("Authorization", "Bearer " + custAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shipmentCode").value("CUSTA-SHP-1"))
                .andExpect(jsonPath("$.driverName").doesNotExist())
                .andExpect(jsonPath("$.vehicleCode").doesNotExist());

        // Public receiver tracking works unauthenticated via UUID trackingToken only
        mockMvc.perform(get("/api/public/tracking/" + custAShipment.getPublicTrackingToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.originCity").value("Austin"))
                .andExpect(jsonPath("$.destinationCity").value("Dallas"))
                .andExpect(jsonPath("$.progressPercent").value(0))
                .andExpect(jsonPath("$.estimatedWindow").isNotEmpty())
                .andExpect(jsonPath("$.driverName").doesNotExist());

        // Sequential DB IDs are rejected with 404
        mockMvc.perform(get("/api/public/tracking/1"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/public/tracking/not-a-valid-token"))
                .andExpect(status().isNotFound());

        // Public tracking endpoint enforces 30 req/min per IP rate limit
        for (int i = 0; i < 31; i++) {
            var mvcRes = mockMvc.perform(get("/api/public/tracking/" + custAShipment.getPublicTrackingToken())
                            .with(req -> {
                                req.setRemoteAddr("203.0.113.77");
                                return req;
                            }))
                    .andReturn();
            if (i == 30) {
                org.assertj.core.api.Assertions.assertThat(mvcRes.getResponse().getStatus()).isEqualTo(429);
            }
        }
    }
}
