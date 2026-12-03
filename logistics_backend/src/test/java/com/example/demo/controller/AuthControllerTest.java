package com.example.demo.controller;

import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.RegisterRequest;
import com.example.demo.entity.User;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.repository.LocationRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.repository.TelemetryEventRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.security.CustomUserDetails;
import com.example.demo.security.JwtUtil;
import com.example.demo.security.UserDetailsServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(value = AuthController.class,
    excludeAutoConfiguration = {
        org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration.class,
        org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration.class,
        org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration.class
    })
class AuthControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @MockBean private AuthenticationManager authenticationManager;
    @MockBean private UserDetailsServiceImpl userDetailsService;
    @MockBean private JwtUtil jwtUtil;
    @MockBean private UserRepository userRepository;
    @MockBean private PasswordEncoder passwordEncoder;
    @MockBean private ShipmentRepository shipmentRepository;
    @MockBean private OrderRepository orderRepository;
    @MockBean private InventoryItemRepository inventoryRepository;
    @MockBean private VehicleRepository vehicleRepository;
    @MockBean private LocationRepository locationRepository;
    @MockBean private TelemetryEventRepository telemetryRepository;
    @MockBean private StringRedisTemplate stringRedisTemplate;
    @MockBean private EntityManagerFactory entityManagerFactory;
    @MockBean private PlatformTransactionManager transactionManager;

    @Test
    void login_success() throws Exception {
        UserDetails ud = new CustomUserDetails(new User("a@b.com", "pass", User.Role.ADMIN));
        when(userDetailsService.loadUserByUsername("a@b.com")).thenReturn(ud);
        when(jwtUtil.generateToken("a@b.com", "ADMIN")).thenReturn("token-123");

        LoginRequest req = new LoginRequest();
        req.setEmail("a@b.com");
        req.setPassword("secret");

        mockMvc.perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").value("token-123"))
            .andExpect(jsonPath("$.role").value("ADMIN"));
    }

    @Test
    void register_success_alwaysAssignsCustomerAndNormalizesEmail() throws Exception {
        when(userRepository.existsByEmail("a@b.com")).thenReturn(false);
        when(passwordEncoder.encode("secret")).thenReturn("encoded");
        User saved = new User("a@b.com", "encoded", User.Role.CUSTOMER);
        saved.setId(1L);
        when(userRepository.save(any(User.class))).thenReturn(saved);
        when(jwtUtil.generateToken("a@b.com", "CUSTOMER")).thenReturn("token-reg");

        RegisterRequest req = new RegisterRequest();
        req.setEmail("A@B.com");
        req.setPassword("secret");

        mockMvc.perform(post("/api/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").value("token-reg"))
            .andExpect(jsonPath("$.role").value("CUSTOMER"));

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        assertEquals("a@b.com", userCaptor.getValue().getEmail());
        assertEquals(User.Role.CUSTOMER, userCaptor.getValue().getRole());
    }

    @Test
    void register_ignoresCallerSuppliedAdminRoleInJson() throws Exception {
        when(userRepository.existsByEmail("hacker@virex.com")).thenReturn(false);
        when(passwordEncoder.encode("secret123")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jwtUtil.generateToken("hacker@virex.com", "CUSTOMER")).thenReturn("cust-token");

        mockMvc.perform(post("/api/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"hacker@virex.com\",\"password\":\"secret123\",\"role\":\"ADMIN\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.role").value("CUSTOMER"));

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        assertEquals(User.Role.CUSTOMER, userCaptor.getValue().getRole());
    }

    @Test
    void register_duplicateEmail_throws() throws Exception {
        when(userRepository.existsByEmail("a@b.com")).thenReturn(true);
        RegisterRequest req = new RegisterRequest();
        req.setEmail("a@b.com");
        req.setPassword("secret");

        mockMvc.perform(post("/api/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isBadRequest());
    }

    @Test
    void register_validationFailure() throws Exception {
        RegisterRequest req = new RegisterRequest();
        mockMvc.perform(post("/api/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isBadRequest());
    }

    @Test
    void refresh_withValidBearerToken_returnsNewToken() throws Exception {
        CustomUserDetails details = new CustomUserDetails(new User("a@b.com", "pass", User.Role.OPERATOR));
        when(jwtUtil.extractEmail("old-token")).thenReturn("a@b.com");
        when(jwtUtil.validateToken("old-token", details)).thenReturn(true);
        when(userDetailsService.loadUserByUsername("a@b.com")).thenReturn(details);
        when(jwtUtil.generateToken("a@b.com", "OPERATOR")).thenReturn("refreshed-token");

        mockMvc.perform(post("/api/auth/refresh")
                .header("Authorization", "Bearer old-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("refreshed-token"));
    }

    @Test
    void refresh_withoutAuth_rejected() throws Exception {
        mockMvc.perform(post("/api/auth/refresh"))
                .andExpect(status().isForbidden());
    }
}
