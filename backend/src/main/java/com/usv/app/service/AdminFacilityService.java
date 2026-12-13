package com.usv.app.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ro.usv.sport.dto.Facility;
import ro.usv.sport.dto.FacilityHours;
import ro.usv.sport.dto.FacilityPatch;
import ro.usv.sport.dto.FacilityRequest;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * KAN-92 — CRUD administrativ facilități sportive + program săptămânal.
 * Ștergerea este logică ({@code is_active = false}); toate acțiunile scriu în audit_log.
 */
@Service
@RequiredArgsConstructor
public class AdminFacilityService {

    private static final ZoneId BUCHAREST_ZONE = ZoneId.of("Europe/Bucharest");

    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public List<Facility> list(boolean includeInactive) {
        String sql = "SELECT id, name, description, price_per_hour, game_multiplier, is_active FROM facilities"
                + (includeInactive ? "" : " WHERE is_active = TRUE")
                + " ORDER BY id ASC";
        List<Map<String, Object>> facilityRows = jdbcTemplate.queryForList(sql);
        List<Map<String, Object>> hoursRows = jdbcTemplate.queryForList(
                "SELECT facility_id, weekday, open_hour, close_hour FROM facility_hours ORDER BY facility_id ASC, weekday ASC");
        return FacilityMapper.toFacilities(facilityRows, hoursRows);
    }

    @Transactional(readOnly = true)
    public Facility get(Long id) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, name, description, price_per_hour, game_multiplier, is_active FROM facilities WHERE id = ?",
                id);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Facilitatea nu a fost găsită.");
        }
        return FacilityMapper.toFacilities(rows, hoursOf(id)).getFirst();
    }

    @Transactional
    public Facility create(FacilityRequest request) {
        ensureNameUnique(request.getName(), null);
        if (request.getPricePerHour() == null || request.getPricePerHour().compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "pricePerHour trebuie să fie >= 0.");
        }
        BigDecimal multiplier = request.getGameMultiplier() != null ? request.getGameMultiplier() : new BigDecimal("1.50");
        if (multiplier.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "gameMultiplier trebuie să fie > 0.");
        }

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO facilities (name, description, price_per_hour, game_multiplier, is_active) " +
                            "VALUES (?, ?, ?, ?, TRUE)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, request.getName().trim());
            ps.setString(2, request.getDescription());
            ps.setBigDecimal(3, request.getPricePerHour());
            ps.setBigDecimal(4, multiplier);
            return ps;
        }, keyHolder);
        long id = Objects.requireNonNull(keyHolder.getKey()).longValue();

        List<FacilityHours> hours = request.getHours();
        if (hours == null || hours.isEmpty()) {
            // program implicit 08:00–21:00, ca la seed
            hours = new ArrayList<>();
            for (int weekday = 1; weekday <= 7; weekday++) {
                hours.add(new FacilityHours().weekday(weekday).openHour(8).closeHour(21));
            }
        }
        replaceHours(id, hours);

        auditService.log("facility.create", "facility", id,
                "{\"name\":\"" + escape(request.getName()) + "\",\"pricePerHour\":" + request.getPricePerHour() + "}");
        return get(id);
    }

    @Transactional
    public Facility update(Long id, FacilityPatch patch) {
        Facility existing = get(id);

        String name = patch.getName() != null ? patch.getName().trim() : existing.getName();
        if (name.length() < 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Numele trebuie să aibă cel puțin 2 caractere.");
        }
        ensureNameUnique(name, id);

        BigDecimal price = patch.getPricePerHour() != null ? patch.getPricePerHour() : existing.getPricePerHour();
        if (price.compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "pricePerHour trebuie să fie >= 0.");
        }
        BigDecimal multiplier = patch.getGameMultiplier() != null ? patch.getGameMultiplier() : existing.getGameMultiplier();
        if (multiplier.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "gameMultiplier trebuie să fie > 0.");
        }
        Boolean active = patch.getIsActive() != null ? patch.getIsActive() : existing.getIsActive();

        jdbcTemplate.update(
                "UPDATE facilities SET name = ?, description = ?, price_per_hour = ?, game_multiplier = ?, is_active = ? WHERE id = ?",
                name, patch.getDescription() != null ? patch.getDescription() : existing.getDescription(),
                price, multiplier, active, id);

        auditService.log("facility.update", "facility", id,
                "{\"name\":\"" + escape(name) + "\",\"pricePerHour\":" + price
                        + ",\"gameMultiplier\":" + multiplier + ",\"isActive\":" + active + "}");
        return get(id);
    }

    /**
     * Ștergere logică: refuză (409) dacă există rezervări active viitoare.
     */
    @Transactional
    public void deactivate(Long id) {
        get(id); // 404 dacă nu există
        Timestamp now = Timestamp.valueOf(LocalDateTime.now(BUCHAREST_ZONE));
        Integer futureActive = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE facility_id = ? " +
                        "AND status IN ('in_asteptare','aprobata') AND start_at > ?",
                Integer.class, id, now);
        if (futureActive != null && futureActive > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Facilitatea are rezervări active viitoare și nu poate fi dezactivată.");
        }
        jdbcTemplate.update("UPDATE facilities SET is_active = FALSE WHERE id = ?", id);
        auditService.log("facility.deactivate", "facility", id, "{\"isActive\":false}");
    }

    @Transactional
    public Facility replaceHours(Long id, List<FacilityHours> hours) {
        get(id); // 404 dacă nu există
        validateHours(hours);
        jdbcTemplate.update("DELETE FROM facility_hours WHERE facility_id = ?", id);
        for (FacilityHours h : hours) {
            jdbcTemplate.update(
                    "INSERT INTO facility_hours (facility_id, weekday, open_hour, close_hour) VALUES (?, ?, ?, ?)",
                    id, h.getWeekday(), h.getOpenHour(), h.getCloseHour());
        }
        auditService.log("facility.hours.update", "facility", id, "{\"hours\":" + hours.size() + "}");
        return get(id);
    }

    private void validateHours(List<FacilityHours> hours) {
        if (hours == null || hours.size() != 7) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Programul trebuie să conțină exact 7 intrări (câte una pe zi).");
        }
        Set<Integer> weekdays = new HashSet<>();
        for (FacilityHours h : hours) {
            if (h.getWeekday() == null || h.getWeekday() < 1 || h.getWeekday() > 7
                    || !weekdays.add(h.getWeekday())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Fiecare zi a săptămânii (1–7) trebuie să apară exact o dată.");
            }
            if (h.getOpenHour() == null || h.getOpenHour() < 0 || h.getOpenHour() > 23
                    || h.getCloseHour() == null || h.getCloseHour() < 1 || h.getCloseHour() > 24
                    || h.getCloseHour() <= h.getOpenHour()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Program invalid pentru ziua " + h.getWeekday()
                                + " (openHour 0–23, closeHour 1–24, closeHour > openHour).");
            }
        }
    }

    private void ensureNameUnique(String name, Long excludeId) {
        List<Long> existing = excludeId == null
                ? jdbcTemplate.queryForList("SELECT id FROM facilities WHERE name = ?", Long.class, name)
                : jdbcTemplate.queryForList("SELECT id FROM facilities WHERE name = ? AND id <> ?", Long.class, name, excludeId);
        if (!existing.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Există deja o facilitate cu acest nume.");
        }
    }

    private List<Map<String, Object>> hoursOf(Long facilityId) {
        return jdbcTemplate.queryForList(
                "SELECT facility_id, weekday, open_hour, close_hour FROM facility_hours WHERE facility_id = ? ORDER BY weekday ASC",
                facilityId);
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
