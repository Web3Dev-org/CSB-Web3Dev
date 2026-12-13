package com.usv.app.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ro.usv.sport.dto.AppSettings;
import ro.usv.sport.dto.AppSettingsPatch;
import ro.usv.sport.dto.CreateTermsRequest;
import ro.usv.sport.dto.Equipment;
import ro.usv.sport.dto.EquipmentPatch;
import ro.usv.sport.dto.EquipmentRequest;
import ro.usv.sport.dto.TermsVersion;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * KAN-97 — setări globale (whitelist), versiuni termeni și CRUD echipamente.
 * Toate acțiunile scriu în audit_log.
 */
@Service
@RequiredArgsConstructor
public class AdminSettingsService {

    private static final ZoneId BUCHAREST_ZONE = ZoneId.of("Europe/Bucharest");

    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;
    private final AppService appService;

    // ==================== SETĂRI ====================

    @Transactional
    public AppSettings updateSettings(AppSettingsPatch patch) {
        if (patch == null) {
            return appService.getSettings();
        }
        if (patch.getCancellationHours() != null) {
            ensureNonNegative("cancellationHours", patch.getCancellationHours());
            upsertSetting("cancellation_hours", String.valueOf(patch.getCancellationHours()));
        }
        if (patch.getArrivalMinutes() != null) {
            ensureNonNegative("arrivalMinutes", patch.getArrivalMinutes());
            upsertSetting("arrival_minutes", String.valueOf(patch.getArrivalMinutes()));
        }
        if (patch.getBookingHorizonDays() != null) {
            if (patch.getBookingHorizonDays() < 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "bookingHorizonDays trebuie să fie >= 1.");
            }
            upsertSetting("booking_horizon_days", String.valueOf(patch.getBookingHorizonDays()));
        }
        if (patch.getCurrency() != null) {
            String currency = patch.getCurrency().trim().toUpperCase(java.util.Locale.ROOT);
            if (!currency.matches("[A-Z]{3}")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "currency trebuie să fie un cod ISO 4217 de exact 3 litere mari.");
            }
            upsertSetting("currency", currency);
        }

        auditService.log("settings.update", "app_settings",
                "{\"cancellationHours\":" + patch.getCancellationHours()
                        + ",\"arrivalMinutes\":" + patch.getArrivalMinutes()
                        + ",\"bookingHorizonDays\":" + patch.getBookingHorizonDays()
                        + ",\"currency\":" + quote(patch.getCurrency()) + "}");
        return appService.getSettings();
    }

    private void upsertSetting(String key, String value) {
        jdbcTemplate.update(
                "INSERT INTO app_settings (setting_key, setting_value) VALUES (?, ?) " +
                        "ON DUPLICATE KEY UPDATE setting_value = VALUES(setting_value)",
                key, value);
    }

    private static void ensureNonNegative(String field, int value) {
        if (value < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " trebuie să fie >= 0.");
        }
    }

    // ==================== TERMENI ====================

    @Transactional(readOnly = true)
    public List<TermsVersion> listTermsVersions() {
        return jdbcTemplate.query(
                "SELECT id, body, published_at, is_current FROM terms_versions ORDER BY published_at DESC, id DESC",
                (rs, rowNum) -> new TermsVersion()
                        .id(rs.getLong("id"))
                        .body(rs.getString("body"))
                        .publishedAt(FacilityMapper.toLocalDateTime(rs.getTimestamp("published_at"))
                                .atZone(BUCHAREST_ZONE).toOffsetDateTime())
                        .isCurrent(rs.getBoolean("is_current")));
    }

    @Transactional
    public TermsVersion publishTerms(CreateTermsRequest request) {
        if (request.getBody() == null || request.getBody().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Textul termenilor nu poate fi gol.");
        }
        // un singur rând curent (ux_terms_single_current): mai întâi dezactivăm vechiul
        jdbcTemplate.update("UPDATE terms_versions SET is_current = FALSE WHERE is_current = TRUE");

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO terms_versions (body, is_current) VALUES (?, TRUE)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, request.getBody());
            return ps;
        }, keyHolder);
        long id = Objects.requireNonNull(keyHolder.getKey()).longValue();

        auditService.log("terms.publish", "terms_version", id, "{\"bodyLength\":" + request.getBody().length() + "}");
        return listTermsVersions().stream().filter(t -> t.getId() == id).findFirst().orElseThrow();
    }

    // ==================== ECHIPAMENTE ====================

    @Transactional(readOnly = true)
    public List<Equipment> listEquipment(boolean includeInactive) {
        String sql = "SELECT id, name, price, stock, is_active FROM equipment"
                + (includeInactive ? "" : " WHERE is_active = TRUE")
                + " ORDER BY id ASC";
        return jdbcTemplate.query(sql, (rs, rowNum) -> new Equipment()
                .id(rs.getLong("id"))
                .name(rs.getString("name"))
                .price(rs.getBigDecimal("price"))
                .stock(rs.getObject("stock") != null ? rs.getInt("stock") : null)
                .isActive(rs.getBoolean("is_active")));
    }

    @Transactional
    public Equipment createEquipment(EquipmentRequest request) {
        if (request.getPrice() == null || request.getPrice().compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "price trebuie să fie >= 0.");
        }
        ensureEquipmentNameUnique(request.getName(), null);

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO equipment (name, price, stock, is_active) VALUES (?, ?, ?, TRUE)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, request.getName().trim());
            ps.setBigDecimal(2, request.getPrice());
            if (request.getStock() != null) {
                ps.setInt(3, request.getStock());
            } else {
                ps.setNull(3, java.sql.Types.INTEGER);
            }
            return ps;
        }, keyHolder);
        long id = Objects.requireNonNull(keyHolder.getKey()).longValue();

        auditService.log("equipment.create", "equipment", id,
                "{\"name\":" + quote(request.getName()) + ",\"price\":" + request.getPrice() + "}");
        return getEquipment(id);
    }

    @Transactional
    public Equipment updateEquipment(Long id, EquipmentPatch patch) {
        Equipment existing = getEquipment(id);

        String name = patch.getName() != null ? patch.getName().trim() : existing.getName();
        if (name.length() < 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Numele trebuie să aibă cel puțin 2 caractere.");
        }
        ensureEquipmentNameUnique(name, id);
        BigDecimal price = patch.getPrice() != null ? patch.getPrice() : existing.getPrice();
        if (price.compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "price trebuie să fie >= 0.");
        }
        Integer stock = patch.getStock() != null ? patch.getStock() : existing.getStock();
        boolean active = patch.getIsActive() != null ? patch.getIsActive() : Boolean.TRUE.equals(existing.getIsActive());

        jdbcTemplate.update(
                "UPDATE equipment SET name = ?, price = ?, stock = ?, is_active = ? WHERE id = ?",
                name, price, stock, active, id);

        auditService.log("equipment.update", "equipment", id,
                "{\"name\":" + quote(name) + ",\"price\":" + price + ",\"isActive\":" + active + "}");
        return getEquipment(id);
    }

    @Transactional
    public void deactivateEquipment(Long id) {
        getEquipment(id); // 404
        jdbcTemplate.update("UPDATE equipment SET is_active = FALSE WHERE id = ?", id);
        auditService.log("equipment.deactivate", "equipment", id, "{\"isActive\":false}");
    }

    @Transactional(readOnly = true)
    public Equipment getEquipment(Long id) {
        List<Equipment> rows = jdbcTemplate.query(
                "SELECT id, name, price, stock, is_active FROM equipment WHERE id = ?",
                (rs, rowNum) -> new Equipment()
                        .id(rs.getLong("id"))
                        .name(rs.getString("name"))
                        .price(rs.getBigDecimal("price"))
                        .stock(rs.getObject("stock") != null ? rs.getInt("stock") : null)
                        .isActive(rs.getBoolean("is_active")),
                id);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Echipamentul nu a fost găsit.");
        }
        return rows.getFirst();
    }

    private void ensureEquipmentNameUnique(String name, Long excludeId) {
        List<Long> existing = excludeId == null
                ? jdbcTemplate.queryForList("SELECT id FROM equipment WHERE name = ?", Long.class, name)
                : jdbcTemplate.queryForList("SELECT id FROM equipment WHERE name = ? AND id <> ?", Long.class, name, excludeId);
        if (!existing.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Există deja un echipament cu acest nume.");
        }
    }

    private static String quote(String value) {
        return value == null ? "null"
                : "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
