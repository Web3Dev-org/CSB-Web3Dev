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
import ro.usv.sport.dto.Facility;
import ro.usv.sport.dto.FacilityHours;
import ro.usv.sport.dto.FacilityPatch;
import ro.usv.sport.dto.FacilityRequest;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * KAN-92: CRUD facilități — creare (nume unic), program săptămânal,
 * dezactivare logică cu protecție la rezervări active viitoare (409).
 */
@SpringBootTest
@Transactional
class AdminFacilityServiceTest {

    private static final ZoneId BUCHAREST_ZONE = ZoneId.of("Europe/Bucharest");
    private static final String ADMIN_EMAIL = "admin-facilities@test.usv.ro";

    @Autowired
    private AdminFacilityService adminFacilityService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update(
                "INSERT INTO users (email, password_hash, full_name, role, status_code, status_verified, is_active) " +
                        "VALUES (?, ?, 'Admin Test', 'admin', 'extern', TRUE, TRUE)",
                ADMIN_EMAIL, passwordEncoder.encode("ParolaSigura123!"));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(ADMIN_EMAIL, null, List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private FacilityRequest newFacility(String name) {
        return new FacilityRequest()
                .name(name)
                .description("Sală de test")
                .pricePerHour(new BigDecimal("25.00"))
                .gameMultiplier(new BigDecimal("1.50"));
    }

    @Test
    void createWithDefaultHoursAndListIncludesIt() {
        Facility created = adminFacilityService.create(newFacility("Sala Test KAN92"));
        assertThat(created.getId()).isPositive();
        assertThat(created.getHours()).hasSize(7);
        assertThat(Boolean.TRUE.equals(created.getIsActive())).isTrue();

        assertThat(adminFacilityService.list(true))
                .anyMatch(f -> f.getId().equals(created.getId()) && f.getName().equals("Sala Test KAN92"));
        // doar active în listarea publică
        assertThat(adminFacilityService.list(false))
                .anyMatch(f -> f.getId().equals(created.getId()));
    }

    @Test
    void duplicateNameIs409() {
        adminFacilityService.create(newFacility("Sala Unică KAN92"));
        assertThatThrownBy(() -> adminFacilityService.create(newFacility("Sala Unică KAN92")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void invalidHoursAreRejected() {
        Facility created = adminFacilityService.create(newFacility("Sala Program KAN92"));
        List<FacilityHours> bad = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            bad.add(new FacilityHours().weekday(i).openHour(8).closeHour(21));
        }
        assertThatThrownBy(() -> adminFacilityService.replaceHours(created.getId(), bad))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void deactivateWithFutureActiveBookingIs409() {
        Facility created = adminFacilityService.create(newFacility("Sala Bloc KAN92"));
        long userId = insertUser();
        Timestamp future = Timestamp.valueOf(LocalDateTime.now(BUCHAREST_ZONE).plusDays(2).withHour(10)
                .withMinute(0).withSecond(0).withNano(0));
        jdbcTemplate.update(
                "INSERT INTO bookings (user_id, facility_id, type, status, start_at, hours_count, unit_price, " +
                        "base_amount, equipment_amount, discount_percent, discount_amount, total_amount, " +
                        "terms_version_id, terms_accepted_at) " +
                        "VALUES (?, ?, 'ora', 'aprobata', ?, 1, 25, 25, 0, 0, 0, 25, 1, ?)",
                userId, created.getId(), future, future);

        assertThatThrownBy(() -> adminFacilityService.deactivate(created.getId()))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void deactivateWithoutFutureBookingsWorksAndHidesFromPublicList() {
        Facility created = adminFacilityService.create(newFacility("Sala Dezactivare KAN92"));
        adminFacilityService.deactivate(created.getId());

        assertThat(adminFacilityService.list(true))
                .anyMatch(f -> f.getId().equals(created.getId()) && Boolean.FALSE.equals(f.getIsActive()));
        assertThat(adminFacilityService.list(false))
                .noneMatch(f -> f.getId().equals(created.getId()));

        // reactivare prin PATCH
        Facility reactivated = adminFacilityService.update(created.getId(),
                new FacilityPatch().isActive(true));
        assertThat(Boolean.TRUE.equals(reactivated.getIsActive())).isTrue();
    }

    private long insertUser() {
        String email = "client-facility@test.usv.ro";
        jdbcTemplate.update(
                "INSERT INTO users (email, password_hash, full_name, role, status_code, status_verified, is_active) " +
                        "VALUES (?, ?, 'Client Test', 'user', 'student', FALSE, TRUE)",
                email, passwordEncoder.encode("ParolaSigura123!"));
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }
}
