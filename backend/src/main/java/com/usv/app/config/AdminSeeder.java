package com.usv.app.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.usv.app.entity.User;
import com.usv.app.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * Seed pentru PRIMUL admin, doar la instalare. În profil {@code prod} contul vine
 * obligatoriu din {@code APP_ADMIN_EMAIL} / {@code APP_ADMIN_PASSWORD} (fără default,
 * vezi {@link ProdFailFastGuard}); în dev se folosesc valorile implicite locale.
 * După instalare, adminii se gestionează din UI (KAN-95).
 */
@Component
@RequiredArgsConstructor
public class AdminSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;

    @Value("${app.admin.email:admin@usv.ro}")
    private String adminEmail;

    @Value("${app.admin.password:AdminUSV2026!}")
    private String adminPassword;

    @Override
    public void run(String... args) {
        if (!userRepository.existsByEmail(adminEmail)) {
            User admin = new User();
            admin.setEmail(adminEmail);
            admin.setPasswordHash(passwordEncoder.encode(adminPassword));
            admin.setFullName("Administrator Sport USV");
            admin.setRole(User.Role.admin);
            admin.setStatusVerified(true);
            admin.setStatusVerifiedAt(java.time.LocalDateTime.now());
            admin = userRepository.save(admin);

            // KAN-89: seed-ul adminului este trasabil în audit_log
            Long adminId = admin.getId();
            jdbcTemplate.update(
                    "INSERT INTO audit_log (actor_id, action, entity, entity_id, details) VALUES (?, ?, ?, ?, ?)",
                    adminId,
                    "admin.seeded",
                    "user",
                    adminId,
                    "{\"email\": " + quoteJson(adminEmail) + "}");
        }
    }

    private static String quoteJson(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
