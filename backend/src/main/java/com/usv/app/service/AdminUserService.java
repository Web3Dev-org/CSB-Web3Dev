package com.usv.app.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ro.usv.sport.dto.AdminUser;
import ro.usv.sport.dto.AdminUserDetail;
import ro.usv.sport.dto.AdminUserPage;
import ro.usv.sport.dto.BookingSummary;
import ro.usv.sport.dto.BookingStatus;
import ro.usv.sport.dto.BookingType;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * KAN-93/KAN-94 — managementul utilizatorilor din panoul admin:
 * listare cu căutare/filtre/paginare, detaliu cu istoric rezervări.
 */
@Service
@RequiredArgsConstructor
public class AdminUserService {

    private static final ZoneId BUCHAREST_ZONE = ZoneId.of("Europe/Bucharest");

    private final JdbcTemplate jdbcTemplate;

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
