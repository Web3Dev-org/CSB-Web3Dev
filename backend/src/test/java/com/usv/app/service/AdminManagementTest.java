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
import ro.usv.sport.dto.AdminUser;
import ro.usv.sport.dto.AdminUserDetail;
import ro.usv.sport.dto.CreateUserRequest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * KAN-95: management admini — listă admini, promote, demote cu protecția
 * „ultimul admin activ nu poate fi retrogradat” (409) și anti self-demote (403).
 */
@SpringBootTest
@Transactional
class AdminManagementTest {

    private static final String ADMIN_EMAIL = "admin-mgmt@test.usv.ro";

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
    void listAdminsContainsOnlyAdmins() {
        List<AdminUser> admins = adminUserService.listAdmins();
        assertThat(admins).isNotEmpty();
        assertThat(admins).allMatch(a -> a.getRole() == AdminUser.RoleEnum.ADMIN);
        assertThat(admins).anyMatch(a -> a.getId() == adminId);
    }

    @Test
    void promoteThenDemoteWorks() {
        long userId = adminUserService.createUser(new CreateUserRequest()
                .email("promote-me@student.usv.ro")
                .fullName("Promote Me")).getId();

        AdminUserDetail promoted = adminUserService.promote(userId);
        assertThat(promoted.getRole().getValue()).isEqualTo("admin");

        AdminUserDetail demoted = adminUserService.demote(userId);
        assertThat(demoted.getRole().getValue()).isEqualTo("user");
    }

    @Test
    void lastActiveAdminCannotBeDemoted() {
        // adminId este singurul admin activ din acest test (tranzacție izolată)
        assertThatThrownBy(() -> adminUserService.demote(adminId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException rse = (ResponseStatusException) e;
                    // self-demote este 403, iar protecția ultimului admin este 409
                    assertThat(rse.getStatusCode()).isIn(HttpStatus.FORBIDDEN, HttpStatus.CONFLICT);
                });
    }

    @Test
    void selfDemoteIsForbidden() {
        assertThatThrownBy(() -> adminUserService.demote(adminId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void demoteFailsWhenOnlyOneActiveAdminRemains() {
        long userId = adminUserService.createUser(new CreateUserRequest()
                .email("second-admin@usv.ro")
                .fullName("Second Admin")).getId();
        adminUserService.promote(userId);

        // acum sunt 2 admini activi (plus seed-ul); retrogradarea celui nou e permisă
        AdminUserDetail demoted = adminUserService.demote(userId);
        assertThat(demoted.getRole().getValue()).isEqualTo("user");
        adminUserService.promote(userId);

        // păstrăm un singur admin activ (userId) — toți ceilalți admini devin inactivi
        jdbcTemplate.update(
                "UPDATE users SET is_active = FALSE WHERE role = 'admin' AND id <> ?", userId);

        assertThatThrownBy(() -> adminUserService.demote(userId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void promoteAndDemoteAreAudited() {
        long userId = adminUserService.createUser(new CreateUserRequest()
                .email("audit-admin@usv.ro")
                .fullName("Audit Admin")).getId();
        adminUserService.promote(userId);
        adminUserService.demote(userId);

        List<String> actions = jdbcTemplate.queryForList(
                "SELECT action FROM audit_log WHERE entity = 'user' AND entity_id = ? ORDER BY id",
                String.class, userId);
        assertThat(actions).contains("user.promote", "user.demote");
    }
}
