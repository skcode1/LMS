package com.example.demo.controller;

import com.example.demo.dto.AdminUserProvisionRequest;
import com.example.demo.dto.AdminUserResponse;
import com.example.demo.entity.SecurityAuditEventType;
import com.example.demo.entity.User;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.repository.OrganizationRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.security.ClientIpResolver;
import com.example.demo.security.LoginProtectionService;
import com.example.demo.security.PasswordPolicyValidator;
import com.example.demo.security.RefreshTokenService;
import com.example.demo.security.SecurityAuditService;
import com.example.demo.security.TenantContext;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicyValidator passwordPolicyValidator;
    private final LoginProtectionService loginProtectionService;
    private final RefreshTokenService refreshTokenService;
    private final SecurityAuditService auditService;
    private final ObjectProvider<OrganizationRepository> organizationRepositoryProvider;
    private ClientIpResolver clientIpResolver = ClientIpResolver.defaultUntrusted();

    @Autowired(required = false)
    public void setClientIpResolver(ClientIpResolver clientIpResolver) {
        if (clientIpResolver != null) {
            this.clientIpResolver = clientIpResolver;
        }
    }

    public AdminUserController(UserRepository userRepository,
                               PasswordEncoder passwordEncoder,
                               PasswordPolicyValidator passwordPolicyValidator,
                               LoginProtectionService loginProtectionService,
                               RefreshTokenService refreshTokenService,
                               SecurityAuditService auditService) {
        this(userRepository, passwordEncoder, passwordPolicyValidator, loginProtectionService,
                refreshTokenService, auditService, null);
    }

    @Autowired
    public AdminUserController(UserRepository userRepository,
                               PasswordEncoder passwordEncoder,
                               PasswordPolicyValidator passwordPolicyValidator,
                               LoginProtectionService loginProtectionService,
                               RefreshTokenService refreshTokenService,
                               SecurityAuditService auditService,
                               ObjectProvider<OrganizationRepository> organizationRepositoryProvider) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicyValidator = passwordPolicyValidator;
        this.loginProtectionService = loginProtectionService;
        this.refreshTokenService = refreshTokenService;
        this.auditService = auditService;
        this.organizationRepositoryProvider = organizationRepositoryProvider;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<AdminUserResponse> provisionUser(
            @Valid @RequestBody AdminUserProvisionRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest) {
        if (request.getRole() == null || request.getRole() == User.Role.CUSTOMER) {
            throw new IllegalArgumentException(
                    "INVALID_PROVISIONING_ROLE: Admin provisioning only supports ADMIN or OPERATOR roles");
        }

        String normalizedEmail = request.getEmail().trim().toLowerCase(Locale.ROOT);
        String callerOrg = TenantContext.resolveCurrentOrganizationId();
        String targetOrg = (request.getOrganizationId() != null && !request.getOrganizationId().isBlank())
                ? TenantContext.normalizeOrganizationId(request.getOrganizationId())
                : callerOrg;
        if (!callerOrg.equals(targetOrg)) {
            throw new AccessDeniedException("Cross-organization user provisioning is forbidden");
        }
        OrganizationRepository orgRepo = organizationRepositoryProvider != null
                ? organizationRepositoryProvider.getIfAvailable()
                : null;
        if (orgRepo != null && !orgRepo.existsByCodeIgnoreCase(targetOrg)) {
            throw new ResourceNotFoundException("Organization not found: " + targetOrg);
        }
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
        user.setOrganizationId(targetOrg);
        user.setPasswordChangedAt(Instant.now());
        user.setMustChangePassword(true);
        User saved = userRepository.save(user);
        passwordPolicyValidator.recordPasswordHash(saved.getId(), saved.getPassword());

        String adminPrincipal = authentication != null ? authentication.getName() : "unknown";
        auditService.record(
                SecurityAuditEventType.ADMIN_USER_PROVISIONED,
                adminPrincipal,
                saved.getEmail(),
                saved.getRole().name(),
                null,
                ipAddress,
                userAgent,
                "SUCCESS",
                null,
                "Provisioned privileged user with mustChangePassword=true role=" + saved.getRole().name()
                        + " org=" + saved.getOrganizationId()
        );

        AdminUserResponse response = new AdminUserResponse(
                saved.getId(),
                saved.getEmail(),
                saved.getRole().name(),
                saved.getOrganizationId(),
                saved.isEnabled(),
                saved.isMustChangePassword(),
                saved.getCreatedAt()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/{id}/unlock")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> unlockUser(@PathVariable Long id,
                                           Authentication authentication,
                                           HttpServletRequest httpRequest) {
        User target = userRepository.findById(id)
                .filter(u -> TenantContext.resolveCurrentOrganizationId().equals(
                        TenantContext.normalizeOrganizationId(u.getOrganizationId())))
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + id));

        String adminPrincipal = authentication != null ? authentication.getName() : "unknown";
        String ipAddress = resolveClientIp(httpRequest);
        String userAgent = httpRequest != null ? httpRequest.getHeader("User-Agent") : null;

        loginProtectionService.unlockAccount(target, adminPrincipal, ipAddress, userAgent);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/revoke-sessions")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> revokeUserSessions(@PathVariable Long id,
                                                   Authentication authentication,
                                                   HttpServletRequest httpRequest) {
        User target = userRepository.findById(id)
                .filter(u -> TenantContext.resolveCurrentOrganizationId().equals(
                        TenantContext.normalizeOrganizationId(u.getOrganizationId())))
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + id));

        target.incrementTokenVersion();
        userRepository.save(target);
        refreshTokenService.revokeAllForUser(target.getId());

        String adminPrincipal = authentication != null ? authentication.getName() : "unknown";
        String ipAddress = resolveClientIp(httpRequest);
        String userAgent = httpRequest != null ? httpRequest.getHeader("User-Agent") : null;

        auditService.record(
                SecurityAuditEventType.ADMIN_SESSIONS_REVOKED,
                adminPrincipal,
                target.getEmail(),
                target.getRole().name(),
                null,
                ipAddress,
                userAgent,
                "SUCCESS",
                null,
                "Administrator revoked all active sessions and incremented tokenVersion"
        );
        return ResponseEntity.noContent().build();
    }

    private String resolveClientIp(HttpServletRequest request) {
        return clientIpResolver.resolveClientIp(request);
    }
}
