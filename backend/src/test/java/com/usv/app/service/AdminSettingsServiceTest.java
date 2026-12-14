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
import ro.usv.sport.dto.AppSettings;
import ro.usv.sport.dto.AppSettingsPatch;
import ro.usv.sport.dto.CreateTermsRequest;
import ro.usv.sport.dto.Equipment;
import ro.usv.sport.dto.EquipmentPatch;
import ro.usv.sport.dto.EquipmentRequest;
import ro.usv.sport.dto.TermsVersion;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * KAN-97: setări globale (whitelist + validări), publicare versiuni termeni
 * (un singur current), CRUD echipamente cu ștergere logică; toate auditate.
 */
@SpringBootTest
@Transactional
class AdminSettingsServiceTest {

    private static final String ADMIN_EMAIL = "admin-settings@test.usv.ro";

    @Autowired
    private AdminSettingsService adminSettingsService;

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

    @Test
    void updateSettingsWhitelistAndValidation() {
        AppSettings updated = adminSettingsService.updateSettings(new AppSettingsPatch()
                .cancellationHours(24)
                .currency("ron")); // case-insensitive → RON
        assertThat(updated.getCancellationHours()).isEqualTo(24);
        assertThat(updated.getCurrency()).isEqualTo("RON");

        assertThatThrownBy(() -> adminSettingsService.updateSettings(
                new AppSettingsPatch().cancellationHours(-1)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> adminSettingsService.updateSettings(
                new AppSettingsPatch().currency("RO")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void publishTermsKeepsSingleCurrentVersion() {
        long before = adminSettingsService.listTermsVersions().stream()
                .filter(TermsVersion::getIsCurrent).count();
        assertThat(before).isEqualTo(1);

        TermsVersion published = adminSettingsService.publishTerms(
                new CreateTermsRequest().body("Termeni noi de test KAN-97"));
        assertThat(published.getIsCurrent()).isTrue();

        List<TermsVersion> all = adminSettingsService.listTermsVersions();
        assertThat(all.stream().filter(TermsVersion::getIsCurrent).count()).isEqualTo(1);
        assertThat(all.getFirst().getId()).isEqualTo(published.getId());

        // rezervările noi cer noua versiune curentă
        Long currentId = jdbcTemplate.queryForObject(
                "SELECT id FROM terms_versions WHERE is_current = TRUE", Long.class);
        assertThat(currentId).isEqualTo(published.getId());
    }

    @Test
    void equipmentCrudWithLogicalDelete() {
        Equipment created = adminSettingsService.createEquipment(new EquipmentRequest()
                .name("Conuri KAN97")
                .price(new BigDecimal("3.50"))
                .stock(20));
        assertThat(created.getIsActive()).isTrue();
        assertThat(created.getStock()).isEqualTo(20);

        Equipment updated = adminSettingsService.updateEquipment(created.getId(),
                new EquipmentPatch().price(new BigDecimal("4.00")).stock(5));
        assertThat(updated.getPrice()).isEqualByComparingTo("4.00");
        assertThat(updated.getStock()).isEqualTo(5);

        adminSettingsService.deactivateEquipment(created.getId());
        assertThat(adminSettingsService.listEquipment(true))
                .anyMatch(e -> e.getId().equals(created.getId()) && Boolean.FALSE.equals(e.getIsActive()));
        assertThat(adminSettingsService.listEquipment(false))
                .noneMatch(e -> e.getId().equals(created.getId()));

        // nume duplicat → 409
        assertThatThrownBy(() -> adminSettingsService.createEquipment(new EquipmentRequest()
                .name("Conuri KAN97").price(BigDecimal.ONE)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void allActionsAreAudited() {
        adminSettingsService.updateSettings(new AppSettingsPatch().arrivalMinutes(15));
        TermsVersion t = adminSettingsService.publishTerms(new CreateTermsRequest().body("t"));
        Equipment eq = adminSettingsService.createEquipment(new EquipmentRequest()
                .name("Audit Echip KAN97").price(BigDecimal.ONE));
        adminSettingsService.deactivateEquipment(eq.getId());

        List<String> actions = jdbcTemplate.queryForList(
                "SELECT action FROM audit_log WHERE actor_id IS NOT NULL ORDER BY id", String.class);
        assertThat(actions).contains("settings.update", "terms.publish", "equipment.create", "equipment.deactivate");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action = 'terms.publish' AND entity_id = ?",
                Integer.class, t.getId())).isEqualTo(1);
    }
}
