package com.example.demo.integration;

import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.Order;
import com.example.demo.entity.Organization;
import com.example.demo.entity.User;
import com.example.demo.entity.Vehicle;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.OrganizationRepository;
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
        vehicleRepository.saveAndFlush(acmeVehicle);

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
    }
}
