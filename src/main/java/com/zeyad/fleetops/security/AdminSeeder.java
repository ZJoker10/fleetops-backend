package com.zeyad.fleetops.security;

import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(prefix = "app.seed.admin", name = "enabled", havingValue = "true")
public class AdminSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminSeeder.class);
    private static final List<String> WEAK_PASSWORDS = List.of("admin", "admin123", "password", "changeme");

    private final SeedAdminProperties properties;
    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public AdminSeeder(
            SeedAdminProperties properties,
            AppUserRepository userRepository,
            PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String username = properties.username() == null ? "admin" : properties.username().trim();
        String password = properties.password();
        if (password == null || password.length() < 8 || WEAK_PASSWORDS.contains(password.toLowerCase())) {
            throw new IllegalStateException(
                    "app.seed.admin.password must be set to a non-trivial value (>= 8 chars) when seeding is enabled");
        }
        if (userRepository.existsByUsername(username)) {
            log.info("Admin user '{}' already exists, skipping seed", username);
            return;
        }
        userRepository.save(new AppUser(
                username,
                passwordEncoder.encode(password),
                UserRole.ADMIN,
                Instant.now()));
        log.info("Seeded admin user '{}'", username);
    }

    @ConfigurationProperties(prefix = "app.seed.admin")
    public record SeedAdminProperties(boolean enabled, String username, String password) {
    }
}
