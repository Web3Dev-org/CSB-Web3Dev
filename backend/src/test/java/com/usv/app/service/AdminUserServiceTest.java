package com.usv.app.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import ro.usv.sport.dto.AdminUserDetail;
import ro.usv.sport.dto.AdminUserPage;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * KAN-93: listă utilizatori cu căutare/filtre/paginare + detaliu cu istoric.
 * Include și unit-test pentru sugestia de statut din domeniul emailului.
 */
@SpringBootTest
@Transactional
class AdminUserServiceTest {

    @Autowired
    private AdminUserService adminUserService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void suggestStatusFromEmailDomain() {
        assertThat(AdminUserService.suggestStatus("ion@student.usv.ro")).isEqualTo("student");
        assertThat(AdminUserService.suggestStatus("prof@usv.ro")).isEqualTo("cadru");
        assertThat(AdminUserService.suggestStatus("x@gmail.com")).isEqualTo("extern");
        assertThat(AdminUserService.suggestStatus("a@info.student.usv.ro")).isEqualTo("student");
        assertThat(AdminUserService.suggestStatus(null)).isNull();
    }

    @Test
    void listFiltersBySearchStatusVerifiedAndRole() {
        insertUser("cautare-student@student.usv.ro", "user", "student", true);
        insertUser("cautare-cadru@usv.ro", "user", "cadru", false);
        insertUser("cautare-admin@usv.ro", "admin", "extern", true);

        AdminUserPage all = adminUserService.list("cautare", null, null, null, null, 0, 50);
        assertThat(all.getContent()).hasSize(3);
        assertThat(all.getTotalElements()).isEqualTo(3);

        AdminUserPage students = adminUserService.list("cautare", "student", null, null, null, 0, 50);
        assertThat(students.getContent()).hasSize(1);
        assertThat(students.getContent().getFirst().getEmail()).isEqualTo("cautare-student@student.usv.ro");
        assertThat(students.getContent().getFirst().getSuggestedStatus().getValue()).isEqualTo("student");

        AdminUserPage unverified = adminUserService.list(null, null, false, null, null, 0, 50);
        assertThat(unverified.getContent())
                .anyMatch(u -> u.getEmail().equals("cautare-cadru@usv.ro"))
                .allMatch(u -> !u.getStatusVerified());

        AdminUserPage admins = adminUserService.list(null, null, null, "admin", null, 0, 50);
        assertThat(admins.getContent()).allMatch(u -> u.getRole().getValue().equals("admin"));

        // paginare
        AdminUserPage page0 = adminUserService.list("cautare", null, null, null, null, 0, 2);
        AdminUserPage page1 = adminUserService.list("cautare", null, null, null, null, 1, 2);
        assertThat(page0.getContent()).hasSize(2);
        assertThat(page1.getContent()).hasSize(1);
        assertThat(page0.getTotalPages()).isEqualTo(2);
    }

    @Test
    void detailContainsBookings() {
        long userId = insertUser("detaliu@student.usv.ro", "user", "student", false);
        AdminUserDetail detail = adminUserService.getDetail(userId);
        assertThat(detail.getEmail()).isEqualTo("detaliu@student.usv.ro");
        assertThat(detail.getBookings()).isNotNull();
        assertThat(detail.getBookingsCount()).isZero();
    }

    private long insertUser(String email, String role, String statusCode, boolean verified) {
        jdbcTemplate.update(
                "INSERT INTO users (email, password_hash, full_name, role, status_code, status_verified, is_active) " +
                        "VALUES (?, ?, ?, ?, ?, ?, TRUE)",
                email, passwordEncoder.encode("ParolaSigura123!"), "Test User " + email, role, statusCode, verified);
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }
}
