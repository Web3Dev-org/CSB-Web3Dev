package com.usv.app.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * KAN-89 §2.4: un token JWT emis înainte de schimbarea parolei
 * ({@code users.password_changed_at}) trebuie respins de filtru.
 */
@SpringBootTest
@Transactional
class JwtAuthenticationFilterTest {

    private static final ZoneId BUCHAREST_ZONE = ZoneId.of("Europe/Bucharest");
    private static final String EMAIL = "token-test@student.usv.ro";

    @Autowired
    private JwtAuthenticationFilter filter;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        jdbcTemplate.update(
                "INSERT INTO users (email, password_hash, full_name, role, status_code, status_verified, is_active) " +
                        "VALUES (?, ?, 'Token Test', 'user', 'student', FALSE, TRUE)",
                EMAIL, passwordEncoder.encode("ParolaSigura123!"));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void tokenIssuedBeforePasswordChangeIsRejected() throws Exception {
        String token = jwtService.generateToken(EMAIL, "user");
        // parola schimbată după emiterea token-ului
        jdbcTemplate.update(
                "UPDATE users SET password_changed_at = ? WHERE email = ?",
                Timestamp.valueOf(LocalDateTime.now(BUCHAREST_ZONE).plusMinutes(5)), EMAIL);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> { };

        filter.doFilterInternal(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void tokenIssuedAfterPasswordChangeIsAccepted() throws Exception {
        jdbcTemplate.update(
                "UPDATE users SET password_changed_at = ? WHERE email = ?",
                Timestamp.valueOf(LocalDateTime.now(BUCHAREST_ZONE).minusMinutes(5)), EMAIL);
        String token = jwtService.generateToken(EMAIL, "user");

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> { };

        filter.doFilterInternal(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getName()).isEqualTo(EMAIL);
    }

    @Test
    void tokenWithoutPasswordChangeIsAccepted() throws Exception {
        String token = jwtService.generateToken(EMAIL, "user");

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> { };

        filter.doFilterInternal(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
    }
}
