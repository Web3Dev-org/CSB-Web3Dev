package com.usv.app.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ro.usv.sport.dto.AdminBookingDetail;
import ro.usv.sport.dto.AdminCalendarDay;
import ro.usv.sport.dto.AdminCalendarSlot;
import ro.usv.sport.dto.AdminStats;
import ro.usv.sport.dto.BookingDetail;
import ro.usv.sport.dto.BookingStatus;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * KAN-96: statistici admin, calendar admin (rezervări + blocări pe sloturi),
 * detaliu rezervare cu client și anulare de către admin (sloturi eliberate,
 * notificare, audit_log).
 */
@SpringBootTest
@Transactional
class AdminStatsCalendarTest {

    private static final ZoneId BUCHAREST_ZONE = ZoneId.of("Europe/Bucharest");
    private static final String ADMIN_EMAIL = "admin-stats@test.usv.ro";

    @Autowired
    private AdminStatsService adminStatsService;

    @Autowired
    private AdminCalendarService adminCalendarService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private long adminId;
    private long userId;

    @BeforeEach
    void setUp() {
        adminId = insertUser(ADMIN_EMAIL, "admin", true);
        userId = insertUser("client-calendar@student.usv.ro", "user", false);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(ADMIN_EMAIL, null, List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private long insertUser(String email, String role, boolean verified) {
        jdbcTemplate.update(
                "INSERT INTO users (email, password_hash, full_name, role, status_code, status_verified, is_active) " +
                        "VALUES (?, ?, ?, ?, 'student', ?, TRUE)",
                email, passwordEncoder.encode("ParolaSigura123!"), "User " + email, role, verified);
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private long insertBooking(int dayOffset, int hour, String status) {
        LocalDateTime start = LocalDateTime.now(BUCHAREST_ZONE).plusDays(dayOffset)
                .withHour(hour).withMinute(0).withSecond(0).withNano(0);
        Timestamp ts = Timestamp.valueOf(start);
        jdbcTemplate.update(
                "INSERT INTO bookings (user_id, facility_id, type, status, start_at, hours_count, unit_price, " +
                        "base_amount, equipment_amount, discount_percent, discount_amount, total_amount, " +
                        "terms_version_id, terms_accepted_at) " +
                        "VALUES (?, 1, 'ora', ?, ?, 2, 40, 80, 0, 0, 0, 80, 1, ?)",
                userId, status, ts, ts);
        long bookingId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbcTemplate.update(
                "INSERT INTO booking_slots (booking_id, facility_id, slot_start) VALUES (?, 1, ?)",
                bookingId, ts);
        return bookingId;
    }

    @Test
    void statsReflectUsersBookingsAndPayments() {
        insertBooking(2, 10, "in_asteptare");
        insertBooking(2, 12, "aprobata");
        long bookingId = insertBooking(3, 10, "aprobata");
        jdbcTemplate.update(
                "INSERT INTO payments (booking_id, amount, currency, method, status, paid_at) " +
                        "VALUES (?, 80, 'RON', 'card_online', 'reusita', ?)",
                bookingId, Timestamp.valueOf(LocalDateTime.now(BUCHAREST_ZONE)));

        AdminStats stats = adminStatsService.getStats();

        assertThat(stats.getTotalUsers()).isGreaterThanOrEqualTo(2);
        assertThat(stats.getUnverifiedStudents()).isGreaterThanOrEqualTo(1);
        assertThat(stats.getPendingRequests()).isGreaterThanOrEqualTo(1);
        assertThat(stats.getActiveFutureBookings()).isGreaterThanOrEqualTo(3);
        assertThat(stats.getRevenueToday()).isEqualByComparingTo(new BigDecimal("80"));
        assertThat(stats.getOccupancy()).isNotEmpty();
        assertThat(stats.getOccupancy().getFirst().getFacilityId()).isEqualTo(1L);
        // 3 ore ocupate (2 + 1) în fereastra de 7 zile
        assertThat(stats.getOccupancy().getFirst().getOccupiedHours()).isGreaterThanOrEqualTo(3);
    }

    @Test
    void calendarShowsBookingsAndBlocks() {
        long bookingId = insertBooking(2, 10, "aprobata");
        LocalDateTime blockStart = LocalDateTime.now(BUCHAREST_ZONE).plusDays(2).withHour(14)
                .withMinute(0).withSecond(0).withNano(0);
        jdbcTemplate.update(
                "INSERT INTO facility_blocks (facility_id, starts_at, ends_at, reason, created_by) VALUES (1, ?, ?, 'Mentenanță', ?)",
                Timestamp.valueOf(blockStart), Timestamp.valueOf(blockStart.plusHours(2)), adminId);

        LocalDate from = LocalDate.now(BUCHAREST_ZONE).plusDays(2);
        List<AdminCalendarDay> days = adminCalendarService.getCalendar(1L, from, from);

        assertThat(days).hasSize(1);
        AdminCalendarDay day = days.getFirst();
        assertThat(day.getSlots()).hasSize(24);

        AdminCalendarSlot booked = day.getSlots().stream()
                .filter(s -> s.getStartTime().equals("10:00")).findFirst().orElseThrow();
        assertThat(booked.getStatus()).isEqualTo(AdminCalendarSlot.StatusEnum.REZERVARE);
        assertThat(booked.getBookingId()).isEqualTo(bookingId);
        assertThat(booked.getClientName()).isEqualTo("User client-calendar@student.usv.ro");
        assertThat(booked.getBookingStatus().getValue()).isEqualTo("aprobata");

        AdminCalendarSlot blocked = day.getSlots().stream()
                .filter(s -> s.getStartTime().equals("14:00")).findFirst().orElseThrow();
        assertThat(blocked.getStatus()).isEqualTo(AdminCalendarSlot.StatusEnum.BLOCAT);
        assertThat(blocked.getReason()).isEqualTo("Mentenanță");

        // 07:00 e închis (program 08–21), 08:00 disponibil
        AdminCalendarSlot closed = day.getSlots().stream()
                .filter(s -> s.getStartTime().equals("07:00")).findFirst().orElseThrow();
        assertThat(closed.getStatus()).isEqualTo(AdminCalendarSlot.StatusEnum.INCHIS);
        AdminCalendarSlot free = day.getSlots().stream()
                .filter(s -> s.getStartTime().equals("08:00")).findFirst().orElseThrow();
        assertThat(free.getStatus()).isEqualTo(AdminCalendarSlot.StatusEnum.DISPONIBIL);
    }

    @Test
    void adminBookingDetailExposesClientAndCancelReleasesSlots() {
        long bookingId = insertBooking(4, 10, "aprobata");

        AdminBookingDetail detail = bookingService.getAdminBookingById(bookingId);
        assertThat(detail.getUserId()).isEqualTo(userId);
        assertThat(detail.getUserEmail()).isEqualTo("client-calendar@student.usv.ro");
        assertThat(detail.getStatus()).isEqualTo(BookingStatus.APROBATA);

        BookingDetail cancelled = bookingService.cancelBookingByAdmin(bookingId, "Eveniment anulat");
        assertThat(cancelled.getStatus()).isEqualTo(BookingStatus.ANULATA);
        assertThat(cancelled.getCancelReason()).isEqualTo("Eveniment anulat");

        // sloturile eliberate
        Integer slots = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM booking_slots WHERE booking_id = ?", Integer.class, bookingId);
        assertThat(slots).isZero();

        // notificare anulare + audit
        Integer notif = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE user_id = ? AND booking_id = ? AND type = 'anulare'",
                Integer.class, userId, bookingId);
        assertThat(notif).isEqualTo(1);
        Integer audit = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action = 'booking.cancel' AND entity_id = ?",
                Integer.class, bookingId);
        assertThat(audit).isEqualTo(1);

        // nu se mai poate anula
        assertThatThrownBy(() -> bookingService.cancelBookingByAdmin(bookingId, "x"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void calendarRejectsUnknownFacility() {
        LocalDate today = LocalDate.now(BUCHAREST_ZONE);
        assertThatThrownBy(() -> adminCalendarService.getCalendar(999999L, today, today))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.NOT_FOUND));
    }
}
