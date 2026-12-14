package com.usv.app.service;

import com.usv.app.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.usv.sport.dto.AuditLogEntry;
import ro.usv.sport.dto.AuditLogPage;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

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

    /**
     * KAN-98: citirea paginată a audit_log cu filtre după actor și entitate.
     */
    @Transactional(readOnly = true)
    public AuditLogPage list(Long actorId, String entity, Integer page, Integer size) {
        int pageNum = page != null ? page : 0;
        int pageSize = size != null ? Math.min(size, 100) : 20;

        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (actorId != null) {
            where.append(" AND a.actor_id = ?");
            params.add(actorId);
        }
        if (entity != null && !entity.isBlank()) {
            where.append(" AND a.entity = ?");
            params.add(entity.trim());
        }

        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_log a" + where, Long.class, params.toArray());
        long totalElements = total != null ? total : 0L;

        List<Object> dataParams = new ArrayList<>(params);
        dataParams.add(pageSize);
        dataParams.add((long) pageNum * pageSize);

        List<AuditLogEntry> content = jdbcTemplate.query(
                "SELECT a.id, a.actor_id, u.email AS actor_email, a.action, a.entity, a.entity_id, " +
                        "CAST(a.details AS CHAR) AS details, a.created_at " +
                        "FROM audit_log a LEFT JOIN users u ON u.id = a.actor_id" + where +
                        " ORDER BY a.created_at DESC, a.id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> new AuditLogEntry()
                        .id(rs.getLong("id"))
                        .actorId(rs.getObject("actor_id") != null ? rs.getLong("actor_id") : null)
                        .actorEmail(rs.getString("actor_email"))
                        .action(rs.getString("action"))
                        .entity(rs.getString("entity"))
                        .entityId(rs.getObject("entity_id") != null ? rs.getLong("entity_id") : null)
                        .details(rs.getString("details"))
                        .createdAt(toOffsetDateTime(rs.getTimestamp("created_at"))),
                dataParams.toArray());

        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / pageSize);
        return new AuditLogPage()
                .content(content)
                .page(pageNum)
                .size(pageSize)
                .totalElements(totalElements)
                .totalPages(totalPages);
    }

    private Long currentUserIdOrNull() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return null;
        }
        return userRepository.findByEmail(auth.getName()).map(u -> u.getId()).orElse(null);
    }

    private static OffsetDateTime toOffsetDateTime(java.sql.Timestamp ts) {
        return ts != null
                ? ts.toLocalDateTime().atZone(ZoneId.of("Europe/Bucharest")).toOffsetDateTime()
                : null;
    }
}
