package com.usv.app.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import ro.usv.sport.dto.BookingDetail;
import ro.usv.sport.dto.BookingRequest;
import ro.usv.sport.dto.BookingType;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Test de regresie KAN-88: reducerea de student se aplică DOAR conturilor cu
 * {@code status_verified = TRUE}. Un cont nou (implicit student, neverificat)
 * trebuie să primească reducere 0 la crearea rezervării.
 */
@SpringBootTest
@Transactional
class BookingDiscountVerificationTest {

    private static final ZoneId BUCHAREST_ZONE = ZoneId.of("Europe/Bucharest");

    @Autowired
    private BookingService bookingService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        // KAN-100 mută prețul pe activity_prices; discount_percent pe statut e 0 implicit.
        // Îl setăm la 50 ca să putem verifica în continuare gate-ul KAN-88 (doar verificat).
        jdbcTemplate.update("UPDATE user_statuses SET discount_percent = 50 WHERE code = 'student'");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void unverifiedStudentGetsZeroDiscount() {
        long userId = insertUser("student-neverificat", false);
        authenticate("student-neverificat@student.usv.ro");

        BookingDetail booking = createBooking(userId, 2, 10);

        assertThat(booking.getDiscountPercent()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(booking.getDiscountAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        // 1 oră Tenis la Sala de sport, tarif student 30 RON/oră, fără reducere (neverificat)
        assertThat(booking.getTotalAmount()).isEqualByComparingTo(new BigDecimal("30.00"));
    }

    @Test
    void verifiedStudentGetsStatusDiscount() {
        long userId = insertUser("student-verificat", true);
        authenticate("student-verificat@student.usv.ro");

        BookingDetail booking = createBooking(userId, 3, 10);

        assertThat(booking.getDiscountPercent()).isEqualByComparingTo(new BigDecimal("50.00"));
        // 1 oră Tenis la Sala de sport, tarif student 30 RON/oră, reducere 50% → 15 RON
        assertThat(booking.getTotalAmount()).isEqualByComparingTo(new BigDecimal("15.00"));
    }

    private long insertUser(String localPart, boolean verified) {
        String email = localPart + "@student.usv.ro";
        jdbcTemplate.update(
                "INSERT INTO users (email, password_hash, full_name, role, status_code, status_verified, is_active) " +
                        "VALUES (?, ?, ?, 'user', 'student', ?, TRUE)",
                email, passwordEncoder.encode("ParolaSigura123!"), "Student Test", verified);
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private void authenticate(String email) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(email, null, List.of()));
    }

    private BookingDetail createBooking(long userId, int dayOffset, int hour) {
        LocalDateTime start = LocalDateTime.now(BUCHAREST_ZONE).plusDays(dayOffset).withHour(hour)
                .withMinute(0).withSecond(0).withNano(0);
        OffsetDateTime startAt = start.atZone(BUCHAREST_ZONE).toOffsetDateTime();

        BookingRequest request = new BookingRequest()
                .facilityId(1L)
                .activityId(4L) // Tenis la Sala de sport (tarif student 30 RON/oră)
                .type(BookingType.ORA)
                .startAt(startAt)
                .hoursCount(1)
                .termsVersionId(1L);

        return bookingService.createBooking(request, UUID.randomUUID());
    }
}
