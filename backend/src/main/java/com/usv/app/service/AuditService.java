package com.usv.app.service;

import com.usv.app.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Scrierea în {@code audit_log} a acțiunilor administrative (KAN-91 … KAN-98).
 * Actorul este utilizatorul autentificat curent (citit din SecurityContext).
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    private final JdbcTemplate jdbcTemplate;
    private final UserRepository userRepository;

    public void log(String action, String entity, Long entityId, String detailsJson) {
        Long actorId = currentUserIdOrNull();
        jdbcTemplate.update(
                "INSERT INTO audit_log (actor_id, action, entity, entity_id, details) VALUES (?, ?, ?, ?, ?)",
                actorId, action, entity, entityId, detailsJson);
    }

    public void log(String action, String entity, String detailsJson) {
        log(action, entity, null, detailsJson);
    }

    private Long currentUserIdOrNull() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return null;
        }
        return userRepository.findByEmail(auth.getName()).map(u -> u.getId()).orElse(null);
    }
}
