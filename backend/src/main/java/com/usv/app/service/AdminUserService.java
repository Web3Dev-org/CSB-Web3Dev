package com.usv.app.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ro.usv.sport.dto.AdminCreatedUser;
import ro.usv.sport.dto.AdminUser;
import ro.usv.sport.dto.AdminUserDetail;
import ro.usv.sport.dto.AdminUserPage;
import ro.usv.sport.dto.BookingSummary;
import ro.usv.sport.dto.BookingStatus;
import ro.usv.sport.dto.BookingType;
import ro.usv.sport.dto.CreateUserRequest;
import ro.usv.sport.dto.PasswordResetResult;
import ro.usv.sport.dto.UpdateAdminUserRequest;
import ro.usv.sport.dto.VerifyStatusRequest;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * KAN-93/KAN-94 — managementul utilizatorilor din panoul admin:
 * listare cu căutare/filtre/paginare, detaliu cu istoric rezervări.
 */
@Service
@RequiredArgsConstructor
public class AdminUserService {

    private static final ZoneId BUCHAREST_ZONE = ZoneId.of("Europe/Bucharest");
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String TEMP_PASSWORD_CHARS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789@#$%";

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final CurrentUser currentUser;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public AdminUserPage list(String q, String status, Boolean verified, String role, Boolean active,
                              Integer page, Integer size) {
        int pageNum = page != null ? page : 0;
        int pageSize = size != null ? Math.min(size, 100) : 20;

        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        if (q != null && !q.isBlank()) {
            where.append(" AND (u.email LIKE ? OR u.full_name LIKE ?)");
            String like = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
            params.add(like);
            params.add(like);
        }
        if (status != null && !status.isBlank()) {
            where.append(" AND u.status_code = ?");
            params.add(status);
        }
        if (verified != null) {
            where.append(" AND u.status_verified = ?");
            params.add(verified);
        }
        if (role != null && !role.isBlank()) {
            where.append(" AND u.role = ?");
            params.add(role);
        }
        if (active != null) {
            where.append(" AND u.is_active = ?");
            params.add(active);
        }

        String from = " FROM users u JOIN user_statuses us ON us.code = u.status_code" + where;

        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*)" + from, Long.class, params.toArray());
        long totalElements = total != null ? total : 0L;

        List<Object> dataParams = new ArrayList<>(params);
        dataParams.add(pageSize);
        dataParams.add((long) pageNum * pageSize);

        List<AdminUser> content = jdbcTemplate.query(
                "SELECT u.id, u.email, u.full_name, u.phone, u.role, u.status_code, " +
                        "us.label AS status_label, u.status_verified, u.status_verified_at, u.status_verified_by, " +
                        "u.is_active, u.created_at, u.last_login_at, " +
                        "(SELECT COUNT(*) FROM bookings b WHERE b.user_id = u.id) AS bookings_count " +
                        from + " ORDER BY u.created_at DESC, u.id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapAdminUser(rs),
                dataParams.toArray());

        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / pageSize);
        return new AdminUserPage()
                .content(content)
                .page(pageNum)
                .size(pageSize)
                .totalElements(totalElements)
                .totalPages(totalPages);
    }

    @Transactional(readOnly = true)
    public AdminUserDetail getDetail(Long id) {
        AdminUser user = findUser(id);

        List<BookingSummary> bookings = jdbcTemplate.query(
                "SELECT id, facility_id, facility_name, type, status, start_at, hours_count, " +
                        "total_amount, is_active_booking, can_cancel " +
                        "FROM v_my_bookings WHERE user_id = ? ORDER BY start_at DESC, id DESC LIMIT 20",
                (rs, rowNum) -> new BookingSummary()
                        .id(rs.getLong("id"))
                        .facilityId(rs.getLong("facility_id"))
                        .facilityName(rs.getString("facility_name"))
                        .type(BookingType.fromValue(rs.getString("type")))
                        .status(BookingStatus.fromValue(rs.getString("status")))
                        .startAt(toOffsetDateTime(rs.getTimestamp("start_at")))
                        .hoursCount(rs.getInt("hours_count"))
                        .totalAmount(rs.getBigDecimal("total_amount"))
                        .isActiveBooking(rs.getBoolean("is_active_booking"))
                        .canCancel(rs.getBoolean("can_cancel")),
                id);

        return new AdminUserDetail()
                .id(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .role(AdminUserDetail.RoleEnum.fromValue(user.getRole().getValue()))
                .statusCode(user.getStatusCode())
                .statusLabel(user.getStatusLabel())
                .statusVerified(user.getStatusVerified())
                .statusVerifiedAt(user.getStatusVerifiedAt())
                .statusVerifiedBy(user.getStatusVerifiedBy())
                .isActive(user.getIsActive())
                .bookingsCount(user.getBookingsCount())
                .suggestedStatus(user.getSuggestedStatus() != null
                        ? AdminUserDetail.SuggestedStatusEnum.fromValue(user.getSuggestedStatus().getValue())
                        : null)
                .createdAt(user.getCreatedAt())
                .lastLoginAt(user.getLastLoginAt())
                .bookings(bookings);
    }

    @Transactional(readOnly = true)
    public AdminUser findUser(Long id) {
        List<AdminUser> users = jdbcTemplate.query(
                "SELECT u.id, u.email, u.full_name, u.phone, u.role, u.status_code, " +
                        "us.label AS status_label, u.status_verified, u.status_verified_at, u.status_verified_by, " +
                        "u.is_active, u.created_at, u.last_login_at, " +
                        "(SELECT COUNT(*) FROM bookings b WHERE b.user_id = u.id) AS bookings_count " +
                        "FROM users u JOIN user_statuses us ON us.code = u.status_code WHERE u.id = ?",
                (rs, rowNum) -> mapAdminUser(rs),
                id);
        if (users.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Utilizatorul nu a fost găsit.");
        }
        return users.getFirst();
    }

    private AdminUser mapAdminUser(java.sql.ResultSet rs) throws java.sql.SQLException {
        String email = rs.getString("email");
        return new AdminUser()
                .id(rs.getLong("id"))
                .email(email)
                .fullName(rs.getString("full_name"))
                .phone(rs.getString("phone"))
                .role(AdminUser.RoleEnum.fromValue(rs.getString("role")))
                .statusCode(rs.getString("status_code"))
                .statusLabel(rs.getString("status_label"))
                .statusVerified(rs.getBoolean("status_verified"))
                .statusVerifiedAt(toOffsetDateTime(rs.getTimestamp("status_verified_at")))
                .statusVerifiedBy(rs.getObject("status_verified_by") != null ? rs.getLong("status_verified_by") : null)
                .isActive(rs.getBoolean("is_active"))
                .bookingsCount(rs.getLong("bookings_count"))
                .suggestedStatus(suggestedStatusEnum(email))
                .createdAt(toOffsetDateTime(rs.getTimestamp("created_at")))
                .lastLoginAt(toOffsetDateTime(rs.getTimestamp("last_login_at")));
    }

    // ==================== KAN-94 — acțiuni pe conturi ====================

    @Transactional
    public AdminCreatedUser createUser(CreateUserRequest request) {
        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);
        Integer existing = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, email);
        if (existing != null && existing > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Există deja un cont înregistrat cu această adresă de e-mail.");
        }

        String statusCode = request.getStatusCode() != null ? request.getStatusCode().getValue() : "student";
        ensureStatusExists(statusCode);
        boolean verified = Boolean.TRUE.equals(request.getStatusVerified());

        String rawPassword = (request.getPassword() != null && !request.getPassword().isBlank())
                ? request.getPassword()
                : generateTempPassword();
        String passwordHash = passwordEncoder.encode(rawPassword);

        Long adminId = currentUser.requireUserId();
        Timestamp now = Timestamp.valueOf(LocalDateTime.now(BUCHAREST_ZONE));

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO users (email, password_hash, full_name, phone, role, status_code, " +
                            "status_verified, status_verified_at, status_verified_by, is_active) " +
                            "VALUES (?, ?, ?, ?, 'user', ?, ?, ?, ?, TRUE)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, email);
            ps.setString(2, passwordHash);
            ps.setString(3, request.getFullName().trim());
            if (request.getPhone() != null && !request.getPhone().isBlank()) {
                ps.setString(4, request.getPhone().trim());
            } else {
                ps.setNull(4, java.sql.Types.VARCHAR);
            }
            ps.setString(5, statusCode);
            ps.setBoolean(6, verified);
            if (verified) {
                ps.setTimestamp(7, now);
                ps.setLong(8, adminId);
            } else {
                ps.setNull(7, java.sql.Types.TIMESTAMP);
                ps.setNull(8, java.sql.Types.BIGINT);
            }
            return ps;
        }, keyHolder);
        long userId = Objects.requireNonNull(keyHolder.getKey()).longValue();

        auditService.log("user.create", "user", userId,
                "{\"email\":\"" + escape(email) + "\",\"statusCode\":\"" + statusCode
                        + "\",\"statusVerified\":" + verified + "}");

        boolean tempGenerated = request.getPassword() == null || request.getPassword().isBlank();
        return toCreatedUser(findUser(userId), tempGenerated ? rawPassword : null);
    }

    @Transactional
    public AdminUserDetail updateUser(Long id, UpdateAdminUserRequest request) {
        guardNotSelf(id, "modifica");
        AdminUser existing = findUser(id);

        String fullName = request.getFullName() != null ? request.getFullName().trim() : existing.getFullName();
        if (fullName.length() < 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Numele complet trebuie să conțină cel puțin 2 caractere.");
        }
        String phone = request.getPhone() != null ? request.getPhone().trim() : existing.getPhone();
        String statusCode = request.getStatusCode() != null ? request.getStatusCode().getValue() : existing.getStatusCode();
        ensureStatusExists(statusCode);
        boolean verified = request.getStatusVerified() != null ? request.getStatusVerified() : existing.getStatusVerified();
        boolean active = request.getIsActive() != null ? request.getIsActive() : existing.getIsActive();

        Long adminId = currentUser.requireUserId();
        Timestamp now = Timestamp.valueOf(LocalDateTime.now(BUCHAREST_ZONE));
        if (verified && !existing.getStatusVerified()) {
            jdbcTemplate.update(
                    "UPDATE users SET full_name = ?, phone = ?, status_code = ?, status_verified = TRUE, " +
                            "status_verified_at = ?, status_verified_by = ?, is_active = ? WHERE id = ?",
                    fullName, phone, statusCode, now, adminId, active, id);
        } else {
            jdbcTemplate.update(
                    "UPDATE users SET full_name = ?, phone = ?, status_code = ?, status_verified = ?, is_active = ? WHERE id = ?",
                    fullName, phone, statusCode, verified, active, id);
        }

        auditService.log("user.update", "user", id,
                "{\"fullName\":\"" + escape(fullName) + "\",\"statusCode\":\"" + statusCode
                        + "\",\"statusVerified\":" + verified + ",\"isActive\":" + active + "}");
        return getDetail(id);
    }

    @Transactional
    public AdminUserDetail verifyStatus(Long id, VerifyStatusRequest request) {
        guardNotSelf(id, "verifica");
        findUser(id);
        String statusCode = request.getStatusCode() != null ? request.getStatusCode().getValue() : null;
        if (statusCode == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "statusCode este obligatoriu.");
        }
        ensureStatusExists(statusCode);

        Long adminId = currentUser.requireUserId();
        Timestamp now = Timestamp.valueOf(LocalDateTime.now(BUCHAREST_ZONE));
        jdbcTemplate.update(
                "UPDATE users SET status_verified = TRUE, status_code = ?, status_verified_at = ?, status_verified_by = ? WHERE id = ?",
                statusCode, now, adminId, id);

        auditService.log("user.verify", "user", id, "{\"statusCode\":\"" + statusCode + "\"}");
        return getDetail(id);
    }

    @Transactional
    public AdminUserDetail unverifyStatus(Long id) {
        guardNotSelf(id, "anula verificarea pentru");
        findUser(id);
        jdbcTemplate.update(
                "UPDATE users SET status_verified = FALSE, status_verified_at = NULL, status_verified_by = NULL WHERE id = ?",
                id);
        auditService.log("user.unverify", "user", id, "{}");
        return getDetail(id);
    }

    @Transactional
    public PasswordResetResult resetPassword(Long id) {
        guardNotSelf(id, "reseta parola pentru");
        findUser(id);
        String tempPassword = generateTempPassword();
        Timestamp now = Timestamp.valueOf(LocalDateTime.now(BUCHAREST_ZONE));
        // KAN-89: password_changed_at invalidează token-urile JWT existente
        jdbcTemplate.update(
                "UPDATE users SET password_hash = ?, password_changed_at = ? WHERE id = ?",
                passwordEncoder.encode(tempPassword), now, id);
        auditService.log("user.password.reset", "user", id, "{}");
        return new PasswordResetResult().temporaryPassword(tempPassword);
    }

    @Transactional
    public AdminUserDetail deactivate(Long id) {
        guardNotSelf(id, "dezactiva");
        AdminUser target = findUser(id);
        if (target.getRole() == AdminUser.RoleEnum.ADMIN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Nu se permite dezactivarea unui cont de admin.");
        }
        jdbcTemplate.update("UPDATE users SET is_active = FALSE WHERE id = ?", id);
        auditService.log("user.deactivate", "user", id, "{}");
        return getDetail(id);
    }

    @Transactional
    public AdminUserDetail reactivate(Long id) {
        guardNotSelf(id, "reactiva");
        findUser(id);
        jdbcTemplate.update("UPDATE users SET is_active = TRUE WHERE id = ?", id);
        auditService.log("user.reactivate", "user", id, "{}");
        return getDetail(id);
    }

    // ==================== KAN-95 — management admini ====================

    @Transactional(readOnly = true)
    public List<AdminUser> listAdmins() {
        return jdbcTemplate.query(
                "SELECT u.id, u.email, u.full_name, u.phone, u.role, u.status_code, " +
                        "us.label AS status_label, u.status_verified, u.status_verified_at, u.status_verified_by, " +
                        "u.is_active, u.created_at, u.last_login_at, " +
                        "(SELECT COUNT(*) FROM bookings b WHERE b.user_id = u.id) AS bookings_count " +
                        "FROM users u JOIN user_statuses us ON us.code = u.status_code " +
                        "WHERE u.role = 'admin' ORDER BY u.created_at ASC, u.id ASC",
                (rs, rowNum) -> mapAdminUser(rs));
    }

    @Transactional
    public AdminUserDetail promote(Long id) {
        AdminUser target = findUser(id);
        if (target.getRole() != AdminUser.RoleEnum.ADMIN) {
            jdbcTemplate.update("UPDATE users SET role = 'admin' WHERE id = ?", id);
            auditService.log("user.promote", "user", id,
                    "{\"email\":\"" + escape(target.getEmail()) + "\"}");
        }
        return getDetail(id);
    }

    @Transactional
    public AdminUserDetail demote(Long id) {
        guardNotSelf(id, "retrograda");
        AdminUser target = findUser(id);
        if (target.getRole() != AdminUser.RoleEnum.ADMIN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Contul nu este admin.");
        }
        Integer otherActiveAdmins = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE role = 'admin' AND is_active = TRUE AND id <> ?",
                Integer.class, id);
        if (otherActiveAdmins == null || otherActiveAdmins == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Trebuie să rămână cel puțin un admin activ — ultimul admin nu poate fi retrogradat.");
        }
        jdbcTemplate.update("UPDATE users SET role = 'user' WHERE id = ?", id);
        auditService.log("user.demote", "user", id,
                "{\"email\":\"" + escape(target.getEmail()) + "\"}");
        return getDetail(id);
    }

    /** Un admin nu își poate modifica propriul cont prin endpoint-urile admin (anti-lockout). */
    private void guardNotSelf(Long targetId, String verb) {
        Long adminId = currentUser.requireUserId();
        if (Objects.equals(adminId, targetId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Nu vă puteți " + verb + " propriul cont prin panoul de admin.");
        }
    }

    private void ensureStatusExists(String statusCode) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_statuses WHERE code = ?", Integer.class, statusCode);
        if (count == null || count == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Statut necunoscut: " + statusCode);
        }
    }

    private static String generateTempPassword() {
        StringBuilder sb = new StringBuilder(16);
        for (int i = 0; i < 16; i++) {
            sb.append(TEMP_PASSWORD_CHARS.charAt(SECURE_RANDOM.nextInt(TEMP_PASSWORD_CHARS.length())));
        }
        return sb.toString();
    }

    private AdminCreatedUser toCreatedUser(AdminUser user, String temporaryPassword) {
        return new AdminCreatedUser()
                .id(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .role(AdminCreatedUser.RoleEnum.fromValue(user.getRole().getValue()))
                .statusCode(user.getStatusCode())
                .statusLabel(user.getStatusLabel())
                .statusVerified(user.getStatusVerified())
                .statusVerifiedAt(user.getStatusVerifiedAt())
                .statusVerifiedBy(user.getStatusVerifiedBy())
                .isActive(user.getIsActive())
                .bookingsCount(user.getBookingsCount())
                .suggestedStatus(user.getSuggestedStatus() != null
                        ? AdminCreatedUser.SuggestedStatusEnum.fromValue(user.getSuggestedStatus().getValue())
                        : null)
                .createdAt(user.getCreatedAt())
                .lastLoginAt(user.getLastLoginAt())
                .temporaryPassword(temporaryPassword);
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /**
     * Sugestie vizuală din domeniul emailului — NU verificare automată:
     * {@code @student.usv.ro} → student, {@code @usv.ro} → cadru, altfel extern.
     */
    static AdminUser.SuggestedStatusEnum suggestedStatusEnum(String email) {
        String suggested = suggestStatus(email);
        return suggested == null ? null : AdminUser.SuggestedStatusEnum.fromValue(suggested);
    }

    static String suggestStatus(String email) {
        if (email == null) {
            return null;
        }
        String lower = email.toLowerCase(Locale.ROOT);
        int at = lower.lastIndexOf('@');
        String domain = at >= 0 ? lower.substring(at + 1) : "";
        if (domain.equals("student.usv.ro") || domain.endsWith(".student.usv.ro")) {
            return "student";
        }
        if (domain.equals("usv.ro") || domain.endsWith(".usv.ro")) {
            return "cadru";
        }
        return "extern";
    }

    private static OffsetDateTime toOffsetDateTime(Object rawValue) {
        return switch (rawValue) {
            case null -> null;
            case LocalDateTime ldt -> ldt.atZone(BUCHAREST_ZONE).toOffsetDateTime();
            case java.sql.Timestamp ts -> ts.toLocalDateTime().atZone(BUCHAREST_ZONE).toOffsetDateTime();
            case OffsetDateTime odt -> odt.atZoneSameInstant(BUCHAREST_ZONE).toOffsetDateTime();
            default -> LocalDateTime.parse(rawValue.toString().replace(" ", "T"))
                    .atZone(BUCHAREST_ZONE).toOffsetDateTime();
        };
    }
}
