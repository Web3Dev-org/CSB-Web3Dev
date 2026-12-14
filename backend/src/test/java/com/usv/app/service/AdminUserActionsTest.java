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
import ro.usv.sport.dto.AdminCreatedUser;
import ro.usv.sport.dto.AdminUserDetail;
import ro.usv.sport.dto.CreateUserRequest;
import ro.usv.sport.dto.PasswordResetResult;
import ro.usv.sport.dto.UpdateAdminUserRequest;
import ro.usv.sport.dto.VerifyStatusRequest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * KAN-94: acțiuni pe conturi — creare student (parolă temporară once),
 * verificare statut (devine eligibil de reduceri), unverify, reset parolă
 * (invalidează token-urile), dezactivare/reactivare, guard self + admin.
 */
@SpringBootTest
@Transactional
class AdminUserActionsTest {

    private static final String ADMIN_EMAIL = "admin-actions@test.usv.ro";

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
    void createUserGeneratesTempPasswordOnceAndDuplicateEmailIs409() {
        AdminCreatedUser created = adminUserService.createUser(new CreateUserRequest()
                .email("nou-student@student.usv.ro")
                .fullName("Student Nou")
                .statusCode(CreateUserRequest.StatusCodeEnum.STUDENT));

        assertThat(created.getId()).isPositive();
        assertThat(created.getRole().getValue()).isEqualTo("user");
        assertThat(created.getStatusVerified()).isFalse();
        assertThat(created.getTemporaryPassword()).isNotBlank();
        // parola temporară este validă (hash-uită corect)
        String hash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE id = ?", String.class, created.getId());
        assertThat(passwordEncoder.matches(created.getTemporaryPassword(), hash)).isTrue();

        assertThatThrownBy(() -> adminUserService.createUser(new CreateUserRequest()
                .email("nou-student@student.usv.ro")
                .fullName("Alt Student")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void verifyThenUnverifyControlsDiscountEligibility() {
        AdminCreatedUser created = adminUserService.createUser(new CreateUserRequest()
                .email("verify-me@student.usv.ro")
                .fullName("Verify Me"));
        long userId = created.getId();

        AdminUserDetail verified = adminUserService.verifyStatus(userId,
                new VerifyStatusRequest().statusCode(VerifyStatusRequest.StatusCodeEnum.STUDENT));
        assertThat(verified.getStatusVerified()).isTrue();
        assertThat(verified.getStatusCode()).isEqualTo("student");
        assertThat(verified.getStatusVerifiedBy()).isEqualTo(adminId);
        assertThat(verified.getStatusVerifiedAt()).isNotNull();

        AdminUserDetail unverified = adminUserService.unverifyStatus(userId);
        assertThat(unverified.getStatusVerified()).isFalse();
        assertThat(unverified.getStatusVerifiedAt()).isNull();
    }

    @Test
    void resetPasswordSetsPasswordChangedAtAndReturnsTempPassword() {
        AdminCreatedUser created = adminUserService.createUser(new CreateUserRequest()
                .email("reset-me@student.usv.ro")
                .fullName("Reset Me")
                .password("ParolaVeche123!"));
        assertThat(created.getTemporaryPassword()).isNull();

        PasswordResetResult result = adminUserService.resetPassword(created.getId());
        assertThat(result.getTemporaryPassword()).isNotBlank();

        Object changedAt = jdbcTemplate.queryForObject(
                "SELECT password_changed_at FROM users WHERE id = ?", Object.class, created.getId());
        assertThat(changedAt).isNotNull();

        String hash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE id = ?", String.class, created.getId());
        assertThat(passwordEncoder.matches(result.getTemporaryPassword(), hash)).isTrue();
    }

    @Test
    void deactivateAdminIs409AndSelfModificationIs403() {
        // adminul curent nu își poate modifica propriul cont
        assertThatThrownBy(() -> adminUserService.deactivate(adminId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> adminUserService.resetPassword(adminId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        // un alt admin nu poate fi dezactivat
        jdbcTemplate.update(
                "INSERT INTO users (email, password_hash, full_name, role, status_code, status_verified, is_active) " +
                        "VALUES ('alt-admin@test.usv.ro', ?, 'Alt Admin', 'admin', 'extern', TRUE, TRUE)",
                passwordEncoder.encode("ParolaSigura123!"));
        long altAdminId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = 'alt-admin@test.usv.ro'", Long.class);
        assertThatThrownBy(() -> adminUserService.deactivate(altAdminId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void deactivateAndReactivateRegularUser() {
        AdminCreatedUser created = adminUserService.createUser(new CreateUserRequest()
                .email("toggle@student.usv.ro")
                .fullName("Toggle Me"));

        AdminUserDetail deactivated = adminUserService.deactivate(created.getId());
        assertThat(deactivated.getIsActive()).isFalse();

        AdminUserDetail reactivated = adminUserService.reactivate(created.getId());
        assertThat(reactivated.getIsActive()).isTrue();
    }

    @Test
    void updateUserEditsNameAndPhoneButNotEmail() {
        AdminCreatedUser created = adminUserService.createUser(new CreateUserRequest()
                .email("edit-me@student.usv.ro")
                .fullName("Edit Me")
                .phone("0700000000"));

        AdminUserDetail updated = adminUserService.updateUser(created.getId(),
                new UpdateAdminUserRequest().fullName("Edit Nou").phone("0711111111"));
        assertThat(updated.getFullName()).isEqualTo("Edit Nou");
        assertThat(updated.getPhone()).isEqualTo("0711111111");
        assertThat(updated.getEmail()).isEqualTo("edit-me@student.usv.ro");
    }

    @Test
    void allActionsAreAudited() {
        AdminCreatedUser created = adminUserService.createUser(new CreateUserRequest()
                .email("audit-me@student.usv.ro")
                .fullName("Audit Me"));
        adminUserService.verifyStatus(created.getId(),
                new VerifyStatusRequest().statusCode(VerifyStatusRequest.StatusCodeEnum.STUDENT));
        adminUserService.resetPassword(created.getId());
        adminUserService.deactivate(created.getId());

        List<String> actions = jdbcTemplate.queryForList(
                "SELECT action FROM audit_log WHERE entity = 'user' AND entity_id = ? ORDER BY id",
                String.class, created.getId());
        assertThat(actions).containsExactly(
                "user.create", "user.verify", "user.password.reset", "user.deactivate");
    }
}
