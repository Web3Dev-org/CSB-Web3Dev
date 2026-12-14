package com.usv.app.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ro.usv.sport.dto.RegisterRequest;
import ro.usv.sport.dto.UpdateUserRequest;
import com.usv.app.service.AuthService;
import com.usv.app.service.NotificationService;
import com.usv.app.service.PaymentService;
import com.usv.app.service.UserService;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * KAN-99 §8 — verificări de securitate:
 * 1. user normal pe /admin/** → 403 application/problem+json
 * 2. nelogat pe /admin/** → 401
 * 3. PATCH /users/me nu poate schimba role/statusCode/statusVerified
 * 4. register nu poate crea admin (campul role din body este ignorat)
 * 5. ownership notificări/plăți (user A nu poate accesa resursa lui B → 403)
 * 6. contul dezactivat invalidează accesul imediat (token refuzat → 401)
 * (7–10 sunt acoperite de BookingDiscountVerificationTest, JwtAuthenticationFilterTest,
 *  ProdFailFastGuardTest și AdminManagementTest/AdminUserActionsTest.)
 */
@SpringBootTest
@Transactional
class SecurityChecksTest {

    private static final ZoneId BUCHAREST_ZONE = ZoneId.of("Europe/Bucharest");

    @Autowired
    @Qualifier("springSecurityFilterChain")
    private jakarta.servlet.Filter springSecurityFilterChain;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserService userService;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private PaymentService paymentService;

    private final ObjectMapper objectMapper = new ObjectMapper()
            .configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private long adminId;
    private long userAId;
    private long userBId;

    @BeforeEach
    void setUp() {
        adminId = insertUser("sec-admin@test.usv.ro", "admin", true);
        userAId = insertUser("user-a@test.usv.ro", "user", true);
        userBId = insertUser("user-b@test.usv.ro", "user", false);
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

    private void authenticateAs(String email) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(email, null, List.of()));
    }

    /** Rulează lanțul de filtre de securitate pe un request mock și întoarce răspunsul. */
    private MockHttpServletResponse runChain(String method, String path, String token, AtomicBoolean reached) throws java.io.UnsupportedEncodingException {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        if (token != null) {
            request.addHeader("Authorization", "Bearer " + token);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain terminal = new FilterChain() {
            @Override
            public void doFilter(ServletRequest req, ServletResponse res) {
                reached.set(true);
            }
        };
        try {
            springSecurityFilterChain.doFilter(request, response, terminal);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return response;
    }

    @Test
    void normalUserGets403ProblemJsonOnAdminEndpoints() throws Exception {
        String token = jwtService.generateToken("user-a@test.usv.ro", "user");
        AtomicBoolean reached = new AtomicBoolean(false);
        MockHttpServletResponse response = runChain("GET", "/admin/users", token, reached);

        assertThat(reached).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(String.valueOf(response.getHeader("Content-Type"))).contains(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(response.getContentAsString()).contains("\"status\": 403");
    }

    @Test
    void anonymousGets401ProblemJsonOnAdminEndpoints() throws Exception {
        AtomicBoolean reached = new AtomicBoolean(false);
        MockHttpServletResponse response = runChain("GET", "/admin/users", null, reached);

        assertThat(reached).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(String.valueOf(response.getHeader("Content-Type"))).contains(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    }

    @Test
    void adminTokenPassesTheAdminGate() throws Exception {
        String token = jwtService.generateToken("sec-admin@test.usv.ro", "admin");
        AtomicBoolean reached = new AtomicBoolean(false);
        MockHttpServletResponse response = runChain("GET", "/admin/users", token, reached);

        assertThat(reached).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void deactivatedAccountTokenIsRejectedImmediately() throws Exception {
        String token = jwtService.generateToken("user-b@test.usv.ro", "user");
        jdbcTemplate.update("UPDATE users SET is_active = FALSE WHERE id = ?", userBId);

        AtomicBoolean reached = new AtomicBoolean(false);
        MockHttpServletResponse response = runChain("GET", "/bookings", token, reached);

        // filtrul nu autentifică contul dezactivat → 401 de la entry point
        assertThat(reached).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void patchMeCannotChangeRoleStatusOrVerification() throws Exception {
        authenticateAs("user-a@test.usv.ro");

        // body „malițios” cu câmpuri interzise — sunt ignorate la deserializare
        String maliciousJson = """
                {"fullName": "User A Modificat", "role": "admin",
                 "statusCode": "extern", "statusVerified": true}
                """;
        UpdateUserRequest request = objectMapper.readValue(maliciousJson, UpdateUserRequest.class);
        var updated = userService.updateCurrentUserProfile(request);

        assertThat(updated.getFullName()).isEqualTo("User A Modificat");
        assertThat(updated.getRole().getValue()).isEqualTo("user");
        assertThat(updated.getStatusCode()).isEqualTo("student");
        assertThat(updated.getStatusVerified()).isTrue(); // era deja verificat în seed

        // și un user neverificat rămâne neverificat după PATCH /users/me
        authenticateAs("user-b@test.usv.ro");
        userService.updateCurrentUserProfile(objectMapper.readValue(
                "{\"statusVerified\": true, \"statusCode\": \"extern\"}", UpdateUserRequest.class));
        var profileB = userService.getCurrentUserProfile();
        assertThat(profileB.getStatusVerified()).isFalse();
        assertThat(profileB.getStatusCode()).isEqualTo("student");
    }

    @Test
    void registerCannotCreateAdmin() throws Exception {
        String maliciousJson = """
                {"email": "viitor-admin@student.usv.ro", "password": "ParolaSigura123!",
                 "fullName": "Viitor Admin", "role": "admin", "statusVerified": true}
                """;
        RegisterRequest request = objectMapper.readValue(maliciousJson, RegisterRequest.class);
        var response = authService.register(request);

        assertThat(response.getUser().getRole().getValue()).isEqualTo("user");
        assertThat(response.getUser().getStatusVerified()).isFalse();
        assertThat(response.getUser().getStatusCode()).isEqualTo("student");
    }

    @Test
    void notificationOwnershipIsEnforced() {
        // notificări pentru A și B
        long notifA = insertNotification(userAId);
        long notifB = insertNotification(userBId);

        authenticateAs("user-b@test.usv.ro");
        // B nu poate citi/șterge notificarea lui A → 403
        assertThatThrownBy(() -> notificationService.markAsRead(notifA))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> notificationService.deleteMine(notifA))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        // B își poate marca propria notificare
        notificationService.markAsRead(notifB);
        Integer readB = jdbcTemplate.queryForObject(
                "SELECT is_read FROM notifications WHERE id = ?", Integer.class, notifB);
        assertThat(readB).isEqualTo(1);

        // ștergere din istoric șterge doar propriile notificări citite
        authenticateAs("user-b@test.usv.ro");
        int deleted = notificationService.deleteReadMine();
        assertThat(deleted).isEqualTo(1);
        assertThat(notificationExists(notifA)).isTrue();
        assertThat(notificationExists(notifB)).isFalse();
    }

    @Test
    void paymentOwnershipIsEnforced() {
        long bookingA = insertBookingFor(userAId);
        long paymentA = insertPayment(bookingA);

        authenticateAs("user-b@test.usv.ro");
        assertThatThrownBy(() -> paymentService.getMyPayment(paymentA))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        authenticateAs("user-a@test.usv.ro");
        assertThat(paymentService.getMyPayment(paymentA).getId()).isEqualTo(paymentA);
    }

    private long insertNotification(long userId) {
        jdbcTemplate.update(
                "INSERT INTO notifications (user_id, type, message) VALUES (?, 'info', 'test')",
                userId);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private boolean notificationExists(long id) {
        Integer c = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE id = ?", Integer.class, id);
        return c != null && c == 1;
    }

    private long insertBookingFor(long userId) {
        Timestamp start = Timestamp.valueOf(LocalDateTime.now(BUCHAREST_ZONE).plusDays(2)
                .withHour(10).withMinute(0).withSecond(0).withNano(0));
        jdbcTemplate.update(
                "INSERT INTO bookings (user_id, facility_id, type, status, start_at, hours_count, unit_price, " +
                        "base_amount, equipment_amount, discount_percent, discount_amount, total_amount, " +
                        "terms_version_id, terms_accepted_at) " +
                        "VALUES (?, 1, 'ora', 'in_asteptare', ?, 1, 40, 40, 0, 0, 0, 40, 1, ?)",
                userId, start, start);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private long insertPayment(long bookingId) {
        jdbcTemplate.update(
                "INSERT INTO payments (booking_id, amount, currency, method, status) " +
                        "VALUES (?, 40, 'RON', 'card_online', 'reusita')",
                bookingId);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }
}
