package com.example.demo.config;

import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Seeds default Admin and Operator accounts on an empty database so fresh
 * deployments can authenticate immediately without manual SQL inserts.
 */
@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String adminEmail;
    private final String adminPassword;
    private final String operatorEmail;
    private final String operatorPassword;

    public DataSeeder(UserRepository userRepository,
                      PasswordEncoder passwordEncoder,
                      @Value("${app.seed.admin-email:}") String adminEmail,
                      @Value("${app.seed.admin-password:}") String adminPassword,
                      @Value("${app.seed.operator-email:}") String operatorEmail,
                      @Value("${app.seed.operator-password:}") String operatorPassword) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
        this.operatorEmail = operatorEmail;
        this.operatorPassword = operatorPassword;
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
        userRepository.save(new User(normalizedEmail, passwordEncoder.encode(rawPassword), role));
        log.info("Seeded default user: {} ({})", normalizedEmail, role);
    }
}
