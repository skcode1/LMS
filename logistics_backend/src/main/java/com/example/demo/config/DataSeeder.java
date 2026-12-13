package com.example.demo.config;

import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import com.example.demo.security.AppSecurityProperties;
import com.example.demo.security.PasswordPolicyValidator;
import java.time.Instant;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicyValidator passwordPolicyValidator;
    private final String adminEmail;
    private final String adminPassword;
    private final String operatorEmail;
    private final String operatorPassword;
    private final boolean requirePasswordChange;

    public DataSeeder(UserRepository userRepository,
                      PasswordEncoder passwordEncoder,
                      String adminEmail,
                      String adminPassword,
                      String operatorEmail,
                      String operatorPassword) {
        this(userRepository, passwordEncoder, null, adminEmail, adminPassword, operatorEmail, operatorPassword, false);
    }

    @Autowired
    public DataSeeder(UserRepository userRepository,
                      PasswordEncoder passwordEncoder,
                      PasswordPolicyValidator passwordPolicyValidator,
                      AppSecurityProperties appSecurityProperties,
                      Environment environment) {
        this(
                userRepository,
                passwordEncoder,
                passwordPolicyValidator,
                resolveSeedValue(appSecurityProperties != null ? appSecurityProperties.getSeed().getAdminEmail() : null,
                        environment, "app.seed.admin-email"),
                resolveSeedValue(appSecurityProperties != null ? appSecurityProperties.getSeed().getAdminPassword() : null,
                        environment, "app.seed.admin-password"),
                resolveSeedValue(appSecurityProperties != null ? appSecurityProperties.getSeed().getOperatorEmail() : null,
                        environment, "app.seed.operator-email"),
                resolveSeedValue(appSecurityProperties != null ? appSecurityProperties.getSeed().getOperatorPassword() : null,
                        environment, "app.seed.operator-password"),
                appSecurityProperties != null && appSecurityProperties.getSeed().isRequirePasswordChange()
        );
    }

    private DataSeeder(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       PasswordPolicyValidator passwordPolicyValidator,
                       String adminEmail,
                       String adminPassword,
                       String operatorEmail,
                       String operatorPassword,
                       boolean requirePasswordChange) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicyValidator = passwordPolicyValidator;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
        this.operatorEmail = operatorEmail;
        this.operatorPassword = operatorPassword;
        this.requirePasswordChange = requirePasswordChange;
    }

    private static String resolveSeedValue(String fromProps, Environment environment, String legacyKey) {
        if (fromProps != null && !fromProps.isBlank()) {
            return fromProps;
        }
        return environment != null ? environment.getProperty(legacyKey, "") : "";
    }

    @Override
    public void run(String... args) {
        if (userRepository.count() == 0) {
            seedUserIfConfigured(adminEmail, adminPassword, User.Role.ADMIN);
            seedUserIfConfigured(operatorEmail, operatorPassword, User.Role.OPERATOR);
        }
    }

    private void seedUserIfConfigured(String email, String rawPassword, User.Role role) {
        if (email == null || email.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            log.warn("Skipping bootstrap {} user seed because email or password is not configured", role);
            return;
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        if (passwordPolicyValidator != null && !passwordPolicyValidator.isCompliant(rawPassword, normalizedEmail)) {
            log.warn("Bootstrap {} password for {} does not meet PasswordPolicyValidator complexity rules; "
                    + "rotate via SEED_{}_PASSWORD or /api/auth/change-password",
                    role, normalizedEmail, role);
        }

        User user = new User(normalizedEmail, passwordEncoder.encode(rawPassword), role);
        user.setPasswordChangedAt(Instant.now());
        user.setMustChangePassword(requirePasswordChange);
        User saved = userRepository.save(user);
        if (passwordPolicyValidator != null && saved != null && saved.getId() != null) {
            passwordPolicyValidator.recordPasswordHash(saved.getId(), saved.getPassword());
        }
        log.info("Seeded default user: {} ({})", normalizedEmail, role);
    }
}
