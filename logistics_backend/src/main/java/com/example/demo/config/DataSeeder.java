package com.example.demo.config;

import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Seeds default Admin and Operator accounts on an empty database so fresh
 * deployments can authenticate immediately without manual SQL inserts.
 */
@Slf4j
@Component
public class DataSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String adminEmail;
    private final String adminPassword;
    private final String operatorEmail;
    private final String operatorPassword;

    public DataSeeder(UserRepository userRepository,
                      PasswordEncoder passwordEncoder,
                      @Value("${app.seed.admin-email:admin@virex.com}") String adminEmail,
                      @Value("${app.seed.admin-password:admin123}") String adminPassword,
                      @Value("${app.seed.operator-email:operator@virex.com}") String operatorEmail,
                      @Value("${app.seed.operator-password:operator123}") String operatorPassword) {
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
            userRepository.save(new User(adminEmail, passwordEncoder.encode(adminPassword), User.Role.ADMIN));
            userRepository.save(new User(operatorEmail, passwordEncoder.encode(operatorPassword), User.Role.OPERATOR));
            log.info("Seeded default users: {} (ADMIN) and {} (OPERATOR)", adminEmail, operatorEmail);
        }
    }
}
