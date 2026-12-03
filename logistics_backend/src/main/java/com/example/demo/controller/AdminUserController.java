package com.example.demo.controller;

import com.example.demo.dto.AdminUserProvisionRequest;
import com.example.demo.dto.AdminUserResponse;
import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import jakarta.validation.Valid;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin-only user provisioning controller for creating privileged ADMIN and OPERATOR accounts.
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public AdminUserController(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<AdminUserResponse> provisionUser(
            @Valid @RequestBody AdminUserProvisionRequest request,
            Authentication authentication) {
        String normalizedEmail = request.getEmail().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new IllegalArgumentException("Email already registered");
        }

        User user = new User(
                normalizedEmail,
                passwordEncoder.encode(request.getPassword()),
                request.getRole()
        );
        User saved = userRepository.save(user);

        String adminPrincipal = authentication != null ? authentication.getName() : "unknown";
        log.info("Security audit: admin={} provisioned user={} with role={}",
                adminPrincipal, saved.getEmail(), saved.getRole());

        AdminUserResponse response = new AdminUserResponse(
                saved.getId(),
                saved.getEmail(),
                saved.getRole().name(),
                saved.isEnabled(),
                saved.getCreatedAt()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
