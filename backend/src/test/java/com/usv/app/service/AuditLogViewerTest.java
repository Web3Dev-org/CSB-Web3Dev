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
import ro.usv.sport.dto.AuditLogPage;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * KAN-98: vizualizatorul audit_log — toate acțiunile admin sunt înregistrate
 * (cu actor) și listarea suportă filtrare după entitate + paginare.
 */
@SpringBootTest
@Transactional
class AuditLogViewerTest {

    private static final String ADMIN_EMAIL = "admin-audit@test.usv.ro";

    @Autowired
    private AuditService auditService;

    @Autowired
    private AdminUserService adminUserService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private long adminId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update(
                "INSERT INTO users (email, password_hash, full_name, role, status_code, status_verified, is_active) " +
                        "VALUES (?, ?, 'Admin Test', 'admin', 'extern', TRUE, TRUE)",
                ADMIN_EMAIL, passwordEncoder.encode("ParolaSigura123!"));
        adminId = jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, ADMIN_EMAIL);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(ADMIN_EMAIL, null, List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void adminActionsAppearInAuditLogWithActor() {
        long userId = adminUserService.createUser(new ro.usv.sport.dto.CreateUserRequest()
                .email("audit-view@student.usv.ro")
                .fullName("Audit View")).getId();
        adminUserService.verifyStatus(userId,
                new ro.usv.sport.dto.VerifyStatusRequest()
                        .statusCode(ro.usv.sport.dto.VerifyStatusRequest.StatusCodeEnum.STUDENT));

        // filtrat după actorul curent — în DB poate exista și intrarea `admin.seeded` a seeder-ului
        AuditLogPage page = auditService.list(adminId, "user", 0, 50);
        assertThat(page.getTotalElements()).isGreaterThanOrEqualTo(2);
        assertThat(page.getContent())
                .allMatch(e -> e.getActorId() != null && e.getActorId() == adminId)
                .anyMatch(e -> e.getAction().equals("user.create") && e.getEntityId() == userId)
                .anyMatch(e -> e.getAction().equals("user.verify") && e.getEntityId() == userId);

        // fără filtru de actor apar și acțiunile celorlalți (ex. seed-ul inițial)
        AuditLogPage unfiltered = auditService.list(null, "user", 0, 50);
        assertThat(unfiltered.getContent())
                .anyMatch(e -> e.getAction().equals("user.create") && e.getEntityId() == userId);

        // filtru după actor
        AuditLogPage byActor = auditService.list(adminId, null, 0, 50);
        assertThat(byActor.getContent()).allMatch(e -> e.getActorId() == adminId);

        // filtru pe alt entitate → gol
        AuditLogPage byEntity = auditService.list(null, "facility_block", 0, 50);
        assertThat(byEntity.getContent()).isEmpty();

        // paginare
        auditService.log("test.action", "user", "{}");
        AuditLogPage p0 = auditService.list(null, "user", 0, 1);
        AuditLogPage p1 = auditService.list(null, "user", 1, 1);
        assertThat(p0.getContent()).hasSize(1);
        assertThat(p0.getTotalPages()).isEqualTo(p1.getTotalPages());
        assertThat(p0.getContent().getFirst().getId())
                .isNotEqualTo(p1.getContent().getFirst().getId());
    }
}
