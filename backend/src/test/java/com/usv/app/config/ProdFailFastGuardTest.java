package com.usv.app.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * KAN-89 §2.2 / §2.3: fără JWT_SECRET valid (și fără APP_ADMIN_* ) în profil prod,
 * aplicația trebuie să refuze să pornească (fail-fast).
 */
class ProdFailFastGuardTest {

    private final ProdFailFastGuard guard = new ProdFailFastGuard();

    private ConfigurableEnvironment env(Map<String, Object> props) {
        StandardEnvironment env = new StandardEnvironment();
        // Izolăm testul de variabilele reale de environment (ex. JWT_SECRET din CI)
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        env.getPropertySources().addFirst(new MapPropertySource("test", props));
        return env;
    }

    @Test
    void prodWithoutJwtSecretFailsFast() {
        ConfigurableEnvironment env = env(Map.of("spring.profiles.active", "prod"));
        assertThatThrownBy(() -> guard.postProcessEnvironment(env, new SpringApplication()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void prodWithDevJwtSecretFailsFast() {
        ConfigurableEnvironment env = env(Map.of(
                "spring.profiles.active", "prod",
                "JWT_SECRET", ProdFailFastGuard.DEV_JWT_SECRET));
        assertThatThrownBy(() -> guard.postProcessEnvironment(env, new SpringApplication()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void prodWithoutAdminEnvFailsFast() {
        ConfigurableEnvironment env = env(Map.of(
                "spring.profiles.active", "prod",
                "JWT_SECRET", "ci-test-secret-key-minimum-32-chars-long"));
        assertThatThrownBy(() -> guard.postProcessEnvironment(env, new SpringApplication()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_ADMIN_EMAIL");
    }

    @Test
    void prodWithDevAdminPasswordFailsFast() {
        ConfigurableEnvironment env = env(Map.of(
                "spring.profiles.active", "prod",
                "JWT_SECRET", "ci-test-secret-key-minimum-32-chars-long",
                "APP_ADMIN_EMAIL", "admin@usv.ro",
                "APP_ADMIN_PASSWORD", ProdFailFastGuard.DEV_ADMIN_PASSWORD));
        assertThatThrownBy(() -> guard.postProcessEnvironment(env, new SpringApplication()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_ADMIN_PASSWORD");
    }

    @Test
    void prodWithAllSecretsStarts() {
        Map<String, Object> props = new HashMap<>();
        props.put("spring.profiles.active", "prod");
        props.put("JWT_SECRET", "ci-test-secret-key-minimum-32-chars-long");
        props.put("APP_ADMIN_EMAIL", "admin@usv.ro");
        props.put("APP_ADMIN_PASSWORD", "parola-seed-prod-2026");
        assertThatCode(() -> guard.postProcessEnvironment(env(props), new SpringApplication()))
                .doesNotThrowAnyException();
    }

    @Test
    void prodWithUnexpandedPlaceholderSecretFailsFast() {
        // podman-compose transmite literal `${JWT_SECRET}` când variabila nu e setată
        ConfigurableEnvironment env = env(Map.of(
                "spring.profiles.active", "prod",
                "JWT_SECRET", "${JWT_SECRET}"));
        assertThatThrownBy(() -> guard.postProcessEnvironment(env, new SpringApplication()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void devWithUnexpandedPlaceholderGetsDevFallback() {
        ConfigurableEnvironment env = env(Map.of("JWT_SECRET", "${JWT_SECRET:-cheie}"));
        guard.postProcessEnvironment(env, new SpringApplication());
        assertThat(env.getProperty("JWT_SECRET")).isEqualTo(ProdFailFastGuard.DEV_JWT_SECRET);
    }

    @Test
    void devWithoutJwtSecretGetsDevFallback() {
        ConfigurableEnvironment env = env(Map.of());
        guard.postProcessEnvironment(env, new SpringApplication());
        assertThat(env.getProperty("JWT_SECRET")).isEqualTo(ProdFailFastGuard.DEV_JWT_SECRET);
    }

    @Test
    void devWithRealJwtSecretKeepsIt() {
        ConfigurableEnvironment env = env(Map.of("JWT_SECRET", "o-secret-real-de-32-caractere!!"));
        guard.postProcessEnvironment(env, new SpringApplication());
        assertThat(env.getProperty("JWT_SECRET")).isEqualTo("o-secret-real-de-32-caractere!!");
    }
}
