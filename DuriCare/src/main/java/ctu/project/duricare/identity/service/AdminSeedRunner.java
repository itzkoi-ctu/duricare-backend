package ctu.project.duricare.identity.service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.repository.UserRepository;

@Component
@ConditionalOnProperty(name = "admin.seed-enabled", havingValue = "true")
public class AdminSeedRunner implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(AdminSeedRunner.class);
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final String email;
    private final String password;

    public AdminSeedRunner(UserRepository users, PasswordEncoder encoder, @Value("${admin.seed-email:}") String email,
            @Value("${admin.seed-password:}") String password) {
        this.users = users;
        this.encoder = encoder;
        this.email = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
        this.password = password;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (email.isBlank() || !email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+") || password == null
                || password.isBlank()) {
            throw new IllegalStateException("Enabled admin seed requires ADMIN_SEED_EMAIL and ADMIN_SEED_PASSWORD");
        }
        // BCrypt only processes the first 72 UTF-8 bytes; never silently truncate credentials.
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException("ADMIN_SEED_PASSWORD exceeds BCrypt's 72-byte limit");
        }
        if (users.findByEmail(email).isPresent()) {
            log.info("Admin seed skipped: user already exists");
            return;
        }
        User admin = new User();
        admin.setEmail(email);
        admin.setPasswordHash(encoder.encode(password));
        admin.setRole(Role.ADMIN);
        users.saveAndFlush(admin);
        log.info("Admin seed created userId={} role=ADMIN", admin.getId());
    }
}
