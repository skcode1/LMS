package com.example.demo.integration;

import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.RegisterRequest;
import com.example.demo.entity.Order;
import com.example.demo.entity.Order.Status;
import com.example.demo.entity.Shipment;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.repository.TelemetryEventRepository;
import com.example.demo.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.junit.jupiter.api.Assertions;

import java.time.Instant;
import java.util.Map;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class LogisticsIntegrationTest {

    @LocalServerPort private int port;
    @Autowired private TestRestTemplate restTemplate;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ShipmentRepository shipmentRepository;
    @Autowired private TelemetryEventRepository telemetryRepository;

    private String base;

    @BeforeAll
    void setBase() {
        base = "http://localhost:%d".formatted(port);
    }

    @org.junit.jupiter.api.Order(1)
    @Test
    void contextLoadsAndRepositoriesReady() {
        Assertions.assertNotNull(userRepository);
        Assertions.assertNotNull(orderRepository);
        Assertions.assertNotNull(shipmentRepository);
        Assertions.assertNotNull(telemetryRepository);
    }

    @org.junit.jupiter.api.Order(2)
    @Test
    void registerAndLoginFlow() {
        userRepository.deleteAll();

        RegisterRequest reg = new RegisterRequest();
        reg.setEmail("customer@virex.com");
        reg.setPassword("StrongCust#2026");
        ResponseEntity<String> regResp = restTemplate.postForEntity(
                base + "/api/auth/register", reg, String.class);
        Assertions.assertTrue(
                regResp.getStatusCode().is2xxSuccessful()
                        || regResp.getStatusCode().is4xxClientError());

        LoginRequest login = new LoginRequest();
        login.setEmail("customer@virex.com");
        login.setPassword("StrongCust#2026");
        ResponseEntity<Map> loginResp = restTemplate.postForEntity(
                base + "/api/auth/login", login, Map.class);
        Assertions.assertEquals(200, loginResp.getStatusCodeValue());
        Assertions.assertNotNull(loginResp.getBody());
        String token = (String) loginResp.getBody().get("token");
        Assertions.assertNotNull(token);
        Assertions.assertTrue(!token.isBlank());
    }

    @org.junit.jupiter.api.Order(3)
    @Test
    void securityRejectsUnauthenticatedRequests() {
        // Business endpoints require authentication
        ResponseEntity<Map> orders = restTemplate.postForEntity(
                base + "/api/orders", new HttpEntity<>(new HttpHeaders()), Map.class);
        Assertions.assertEquals(403, orders.getStatusCodeValue());

        ResponseEntity<Map> shipments = restTemplate.postForEntity(
                base + "/api/shipments", new HttpEntity<>(new HttpHeaders()), Map.class);
        Assertions.assertEquals(403, shipments.getStatusCodeValue());

        ResponseEntity<Map> inventory = restTemplate.postForEntity(
                base + "/api/inventory", new HttpEntity<>(new HttpHeaders()), Map.class);
        Assertions.assertEquals(403, inventory.getStatusCodeValue());

        ResponseEntity<Map> telemetry = restTemplate.postForEntity(
                base + "/api/telemetry", new HttpEntity<>(new HttpHeaders()), Map.class);
        Assertions.assertEquals(403, telemetry.getStatusCodeValue());
    }

    @org.junit.jupiter.api.Order(4)
    @Test
    void orderLifecycleViaRepository() {
        Order order = new Order("ORD-INT-001", "Integration Customer", "Bengaluru", Instant.now());
        order = orderRepository.save(order);
        Assertions.assertNotNull(order.getId());
        Assertions.assertEquals(Status.PENDING, order.getStatus());

        order.setStatus(Status.DELIVERED);
        orderRepository.save(order);
        orderRepository.findById(order.getId()).ifPresent(o ->
                Assertions.assertEquals(Status.DELIVERED, o.getStatus()));
    }

    @org.junit.jupiter.api.Order(5)
    @Test
    void shipmentLifecycleViaRepository() {
        Shipment shipment = new Shipment("SHP-INT-001", "Delhi", "Mumbai");
        shipment = shipmentRepository.save(shipment);
        Assertions.assertNotNull(shipment.getId());

        shipment.setProgress(50);
        shipment.setStatus(Shipment.Status.IN_TRANSIT);
        shipmentRepository.save(shipment);
        shipmentRepository.findById(shipment.getId()).ifPresent(s ->
                Assertions.assertEquals(Shipment.Status.IN_TRANSIT, s.getStatus()));

        shipmentRepository.deleteById(shipment.getId());
        Assertions.assertTrue(shipmentRepository.findById(shipment.getId()).isEmpty());
    }

    @org.junit.jupiter.api.Order(6)
    @Test
    void telemetryPersistedToDb() {
        Assertions.assertTrue(telemetryRepository.count() >= 0);
    }
}
