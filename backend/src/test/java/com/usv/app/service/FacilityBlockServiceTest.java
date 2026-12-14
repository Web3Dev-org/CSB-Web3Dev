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
import ro.usv.sport.dto.FacilityBlock;
import ro.usv.sport.dto.FacilityBlockRequest;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * KAN-91: blocări administrative — creare cu validări (suprapunere → 409),
 * listare, ștergere (sloturile se eliberează prin v_occupied_slots) + audit_log.
 */
@SpringBootTest
@Transactional
class FacilityBlockServiceTest {

    private static final ZoneId BUCHAREST_ZONE = ZoneId.of("Europe/Bucharest");
    private static final String ADMIN_EMAIL = "admin-blocks@test.usv.ro";

    @Autowired
    private FacilityBlockService facilityBlockService;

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

    private FacilityBlockRequest request(long facilityId, int dayOffset, int startHour, int endHour) {
        LocalDateTime start = LocalDateTime.now(BUCHAREST_ZONE).plusDays(dayOffset)
                .withHour(startHour).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime end = start.withHour(endHour);
        return new FacilityBlockRequest()
                .facilityId(facilityId)
                .startsAt(start.atZone(BUCHAREST_ZONE).toOffsetDateTime())
                .endsAt(end.atZone(BUCHAREST_ZONE).toOffsetDateTime())
                .reason("Mentenanță test");
    }

    @Test
    void createListAndDeleteBlock() {
        FacilityBlock created = facilityBlockService.create(request(1L, 3, 10, 12));
        assertThat(created.getId()).isPositive();

        List<FacilityBlock> blocks = facilityBlockService.list(null);
        assertThat(blocks).anyMatch(b -> b.getId().equals(created.getId()));

        // blocarea ocupă sloturile în v_occupied_slots
        Integer occupied = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM v_occupied_slots WHERE facility_id = 1 AND source = 'blocat'",
                Integer.class);
        assertThat(occupied).isNotNull().isGreaterThanOrEqualTo(2);

        facilityBlockService.delete(created.getId());
        assertThat(facilityBlockService.list(null))
                .noneMatch(b -> b.getId().equals(created.getId()));

        Integer occupiedAfter = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM v_occupied_slots WHERE facility_id = 1 AND source = 'blocat'",
                Integer.class);
        assertThat(occupiedAfter).isNotNull().isZero();

        // audit_log a înregistrat ambele acțiuni
        Integer auditCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE entity = 'facility_block' " +
                        "AND action IN ('facility_block.create','facility_block.delete')",
                Integer.class);
        assertThat(auditCount).isEqualTo(2);
    }

    @Test
    void overlappingBlockIsRejectedWith409() {
        facilityBlockService.create(request(1L, 4, 10, 14));
        assertThatThrownBy(() -> facilityBlockService.create(request(1L, 4, 12, 16)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void invalidRangeIsRejectedWith400() {
        FacilityBlockRequest req = request(1L, 5, 12, 10); // endsAt < startsAt
        assertThatThrownBy(() -> facilityBlockService.create(req))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void unknownFacilityIs404() {
        assertThatThrownBy(() -> facilityBlockService.create(request(999999L, 5, 10, 11)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.NOT_FOUND));
    }
}
