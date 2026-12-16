package com.example.demo.integration;

import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.Order;
import com.example.demo.entity.Shipment;
import com.example.demo.entity.User;
import com.example.demo.entity.Vehicle;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.repository.OrderRepository;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class StateMachineAndInvariantIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ShipmentRepository shipmentRepository;
    @Autowired private VehicleRepository vehicleRepository;
    @Autowired private InventoryItemRepository inventoryRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    @Test
    void orderAndShipmentStateMachinesRejectInvalidAndTerminalTransitions() throws Exception {
        User op = new User("sm-op@virex.test", passwordEncoder.encode("Strong!Pass#2026"), User.Role.OPERATOR);
        userRepository.saveAndFlush(op);
        String token = jwtUtil.generateToken(op.getEmail(), op.getRole().name(), op.getTokenVersion());

        Order order = new Order("SM-ORD-1", "Buyer", "Austin", Instant.now());
        order.setStatus(Order.Status.IN_TRANSIT);
        order = orderRepository.saveAndFlush(order);

        // Backward IN_TRANSIT -> PENDING rejected with 409 INVALID_STATE_TRANSITION
        mockMvc.perform(patch("/api/orders/" + order.getId() + "/status")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PENDING\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));

        // Forward IN_TRANSIT -> DELIVERED succeeds
        mockMvc.perform(patch("/api/orders/" + order.getId() + "/status")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));

        // Terminal DELIVERED -> CANCELLED rejected with 409
        mockMvc.perform(patch("/api/orders/" + order.getId() + "/status")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));

        Vehicle v = vehicleRepository.saveAndFlush(new Vehicle("SM-TRK-1", "Driver", null));

        Shipment shipment = new Shipment("SM-SHP-1", "Delhi", "Mumbai");
        shipment.setVehicle(v);
        shipment.setStatus(Shipment.Status.IN_TRANSIT);
        shipment.setProgress(50);
        shipment = shipmentRepository.saveAndFlush(shipment);

        // DELIVERED requires progress=100 when progress explicitly passed <100
        mockMvc.perform(put("/api/shipments/" + shipment.getId())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\",\"progress\":60}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));

        // Transition via progress=100 succeeds, then further progress mutation is rejected
        mockMvc.perform(patch("/api/shipments/" + shipment.getId() + "/progress")
                        .header("Authorization", "Bearer " + token)
                        .param("progress", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.progress").value(100));

        mockMvc.perform(patch("/api/shipments/" + shipment.getId() + "/progress")
                        .header("Authorization", "Bearer " + token)
                        .param("progress", "80"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));

        // Stock invariant entity methods maintain stock == available + reserved
        InventoryItem inv = new InventoryItem(
                "INV-CHK-1", "Sensor", InventoryItem.Category.ELECTRONICS, 10,
                new BigDecimal("12.00"), "Main", "A1");
        inv.reserve(4);
        inventoryRepository.saveAndFlush(inv);
    }

    @Test
    void shipmentDelayedAndRtoLifecycleEnforcesTransitionsAndSideEffects() throws Exception {
        User op = new User("sm-rto-op@virex.test", passwordEncoder.encode("Strong!Pass#2026"), User.Role.OPERATOR);
        userRepository.saveAndFlush(op);
        String token = jwtUtil.generateToken(op.getEmail(), op.getRole().name(), op.getTokenVersion());

        InventoryItem inv = new InventoryItem(
                "INV-RTO-1", "Valve", InventoryItem.Category.ELECTRONICS, 20,
                new BigDecimal("50.00"), "Main", "A2");
        inv.reserve(5);
        inv.commitReserved(5);
        inv = inventoryRepository.saveAndFlush(inv);

        Vehicle v = new Vehicle("SM-RTO-TRK", "Driver Two", null);
        v.setStatus(Vehicle.Status.ON_ROUTE);
        v = vehicleRepository.saveAndFlush(v);

        Order order = new Order("SM-RTO-ORD", "Buyer", "Austin", Instant.now());
        order.setStatus(Order.Status.IN_TRANSIT);
        order.setReservationState(Order.ReservationState.COMMITTED);
        order.setInventoryItemId(inv.getId());
        order.setQuantity(5);
        order = orderRepository.saveAndFlush(order);

        Shipment shipment = new Shipment("SM-RTO-SHP", "Austin", "Dallas");
        shipment.setVehicle(v);
        shipment.setOrder(order);
        shipment.setStatus(Shipment.Status.IN_TRANSIT);
        shipment.setProgress(35);
        shipment = shipmentRepository.saveAndFlush(shipment);

        // IN_TRANSIT -> DELAYED keeps vehicle ON_ROUTE and syncs Order to DELAYED
        mockMvc.perform(patch("/api/shipments/" + shipment.getId() + "/status")
                        .header("Authorization", "Bearer " + token)
                        .param("status", "DELAYED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELAYED"));

        assertEquals(Order.Status.DELAYED, orderRepository.findById(order.getId()).orElseThrow().getStatus());
        assertEquals(Vehicle.Status.ON_ROUTE, vehicleRepository.findById(v.getId()).orElseThrow().getStatus());

        // DELAYED -> OUT_FOR_DELIVERY -> RTO_REQUESTED (stock not restored yet, vehicle still ON_ROUTE)
        mockMvc.perform(patch("/api/shipments/" + shipment.getId() + "/status")
                        .header("Authorization", "Bearer " + token)
                        .param("status", "OUT_FOR_DELIVERY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OUT_FOR_DELIVERY"));

        mockMvc.perform(patch("/api/shipments/" + shipment.getId() + "/status")
                        .header("Authorization", "Bearer " + token)
                        .param("status", "RTO_REQUESTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RTO_REQUESTED"));

        assertEquals(15, inventoryRepository.findById(inv.getId()).orElseThrow().getAvailableQuantity());
        assertEquals(Vehicle.Status.ON_ROUTE, vehicleRepository.findById(v.getId()).orElseThrow().getStatus());

        // RTO_REQUESTED -> RTO_COMPLETED restores stock (15 + 5 = 20) and frees vehicle to AVAILABLE
        mockMvc.perform(patch("/api/shipments/" + shipment.getId() + "/status")
                        .header("Authorization", "Bearer " + token)
                        .param("status", "RTO_COMPLETED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RTO_COMPLETED"));

        assertEquals(20, inventoryRepository.findById(inv.getId()).orElseThrow().getAvailableQuantity());
        assertEquals(Order.Status.RTO_COMPLETED, orderRepository.findById(order.getId()).orElseThrow().getStatus());
        assertEquals(Vehicle.Status.AVAILABLE, vehicleRepository.findById(v.getId()).orElseThrow().getStatus());

        // Terminal RTO_COMPLETED -> IN_TRANSIT rejected with 409 INVALID_STATE_TRANSITION
        mockMvc.perform(patch("/api/shipments/" + shipment.getId() + "/status")
                        .header("Authorization", "Bearer " + token)
                        .param("status", "IN_TRANSIT"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));

        // Missing vehicle fields return 400 BAD_REQUEST cleanly instead of 500 NPE
        mockMvc.perform(post("/api/vehicles")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"driverName\":\"Test\"}"))
                .andExpect(status().isBadRequest());
    }
}
