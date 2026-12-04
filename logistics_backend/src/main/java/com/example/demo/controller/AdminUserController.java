package com.example.demo.controller;

import com.example.demo.dto.AdminUserProvisionRequest;
import com.example.demo.dto.AdminUserResponse;
import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import com.example.demo.security.PasswordPolicyValidator;
import com.example.demo.security.SecurityAuditService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Instant;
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
    private final PasswordPolicyValidator passwordPolicyValidator;
    private final SecurityAuditService auditService;

    public AdminUserController(UserRepository userRepository,
                               PasswordEncoder passwordEncoder,
                               PasswordPolicyValidator passwordPolicyValidator,
                               SecurityAuditService auditService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicyValidator = passwordPolicyValidator;
        this.auditService = auditService;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<AdminUserResponse> provisionUser(
            @Valid @RequestBody AdminUserProvisionRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest) {
        String normalizedEmail = request.getEmail().trim().toLowerCase(Locale.ROOT);
        String ipAddress = resolveClientIp(httpRequest);
        String userAgent = httpRequest != null ? httpRequest.getHeader("User-Agent") : null;

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new IllegalArgumentException("Email already registered");
        }

        passwordPolicyValidator.validate(request.getPassword(), normalizedEmail, ipAddress, userAgent);

        User user = new User(
                normalizedEmail,
                passwordEncoder.encode(request.getPassword()),
                request.getRole()
        );
        user.setPasswordChangedAt(Instant.now());
        User saved = userRepository.save(user);

        String adminPrincipal = authentication != null ? authentication.getName() : "unknown";
        auditService.record(
                "ADMIN_USER_PROVISIONED",
                adminPrincipal,
                saved.getEmail(),
                ipAddress,
                userAgent,
                "SUCCESS",
                "Provisioned user with role=" + saved.getRole().name()
        );

        AdminUserResponse response = new AdminUserResponse(
                saved.getId(),
                saved.getEmail(),
                saved.getRole().name(),
                saved.isEnabled(),
                saved.getCreatedAt()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    private String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
