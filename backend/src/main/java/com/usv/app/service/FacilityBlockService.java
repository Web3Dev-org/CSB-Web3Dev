package com.usv.app.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ro.usv.sport.dto.FacilityBlock;
import ro.usv.sport.dto.FacilityBlockRequest;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * KAN-91 — blocări administrative ale facilităților (mentenanță, competiții).
 * Sloturile blocate apar automat în {@code v_occupied_slots} și devin indisponibile;
 * la ștergerea blocării se eliberează automat.
 */
@Service
@RequiredArgsConstructor
public class FacilityBlockService {

    private static final ZoneId BUCHAREST_ZONE = ZoneId.of("Europe/Bucharest");

    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;
    private final CurrentUser currentUser;

    @Transactional(readOnly = true)
    public List<FacilityBlock> list(Long facilityId) {
        String sql = "SELECT id, facility_id, starts_at, ends_at, reason, created_by FROM facility_blocks";
        List<Object> params = new java.util.ArrayList<>();
        if (facilityId != null) {
            sql += " WHERE facility_id = ?";
            params.add(facilityId);
        }
        sql += " ORDER BY starts_at DESC, id DESC";
        return jdbcTemplate.query(sql, (rs, rowNum) -> new FacilityBlock()
                        .id(rs.getLong("id"))
                        .facilityId(rs.getLong("facility_id"))
                        .startsAt(toOffsetDateTime(rs.getTimestamp("starts_at")))
                        .endsAt(toOffsetDateTime(rs.getTimestamp("ends_at")))
                        .reason(rs.getString("reason"))
                        .createdBy(rs.getObject("created_by") != null ? rs.getLong("created_by") : null),
                params.toArray());
    }

    @Transactional
    public FacilityBlock create(FacilityBlockRequest request) {
        Long facilityId = request.getFacilityId();

        List<Map<String, Object>> facilities = jdbcTemplate.queryForList(
                "SELECT is_active FROM facilities WHERE id = ?", facilityId);
        if (facilities.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Facilitatea nu a fost găsită.");
        }
        if (!Boolean.TRUE.equals(facilities.getFirst().get("is_active"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Facilitatea selectată este inactivă.");
        }

        OffsetDateTime startsAt = request.getStartsAt();
        OffsetDateTime endsAt = request.getEndsAt();
        if (startsAt == null || endsAt == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Intervalul de blocare este obligatoriu.");
        }
        LocalDateTime startsLocal = startsAt.atZoneSameInstant(BUCHAREST_ZONE).toLocalDateTime();
        LocalDateTime endsLocal = endsAt.atZoneSameInstant(BUCHAREST_ZONE).toLocalDateTime();

        if (startsLocal.getMinute() != 0 || startsLocal.getSecond() != 0
                || endsLocal.getMinute() != 0 || endsLocal.getSecond() != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Blocarea trebuie aliniată la oră fixă (:00:00).");
        }
        if (!endsLocal.isAfter(startsLocal)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Sfârșitul blocării trebuie să fie după începutul ei (endsAt > startsAt).");
        }

        Integer overlaps = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM facility_blocks " +
                        "WHERE facility_id = ? AND starts_at < ? AND ends_at > ?",
                Integer.class, facilityId, Timestamp.valueOf(endsLocal), Timestamp.valueOf(startsLocal));
        if (overlaps != null && overlaps > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Intervalul se suprapune cu o blocare existentă pe aceeași facilitate.");
        }

        Long adminId = currentUser.requireUserId();
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO facility_blocks (facility_id, starts_at, ends_at, reason, created_by) " +
                            "VALUES (?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, facilityId);
            ps.setTimestamp(2, Timestamp.valueOf(startsLocal));
            ps.setTimestamp(3, Timestamp.valueOf(endsLocal));
            ps.setString(4, request.getReason());
            if (adminId != null) {
                ps.setLong(5, adminId);
            } else {
                ps.setNull(5, java.sql.Types.BIGINT);
            }
            return ps;
        }, keyHolder);
        long blockId = Objects.requireNonNull(keyHolder.getKey()).longValue();

        auditService.log("facility_block.create", "facility_block", blockId,
                "{\"facilityId\":" + facilityId
                        + ",\"startsAt\":" + quote(startsAt.toString())
                        + ",\"endsAt\":" + quote(endsAt.toString())
                        + ",\"reason\":" + quote(request.getReason()) + "}");

        return new FacilityBlock()
                .id(blockId)
                .facilityId(facilityId)
                .startsAt(startsAt)
                .endsAt(endsAt)
                .reason(request.getReason())
                .createdBy(adminId);
    }

    @Transactional
    public void delete(Long id) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT facility_id, starts_at, ends_at, reason FROM facility_blocks WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Blocarea nu a fost găsită.");
        }
        jdbcTemplate.update("DELETE FROM facility_blocks WHERE id = ?", id);

        Map<String, Object> row = rows.getFirst();
        auditService.log("facility_block.delete", "facility_block", id,
                "{\"facilityId\":" + FacilityMapper.toLong(row.get("facility_id"))
                        + ",\"startsAt\":" + quote(FacilityMapper.toLocalDateTime(row.get("starts_at")).toString())
                        + ",\"endsAt\":" + quote(FacilityMapper.toLocalDateTime(row.get("ends_at")).toString())
                        + ",\"reason\":" + quote(row.get("reason") != null ? row.get("reason").toString() : null) + "}");
    }

    private static String quote(String value) {
        return value == null ? "null"
                : "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static OffsetDateTime toOffsetDateTime(Timestamp ts) {
        return ts != null ? ts.toLocalDateTime().atZone(BUCHAREST_ZONE).toOffsetDateTime() : null;
    }
}
