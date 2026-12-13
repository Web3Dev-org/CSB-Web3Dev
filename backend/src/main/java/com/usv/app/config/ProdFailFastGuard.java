package com.usv.app.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * KAN-89 — guard fail-fast pentru secretele din repo.
 *
 * <p>În profil <b>non-dev</b> (ex. {@code prod}):
 * <ul>
 *   <li>{@code JWT_SECRET} trebuie să fie prezent în environment și diferit de
 *       cheia de dezvoltare cunoscută — altfel aplicația refuză să pornească;</li>
 *   <li>{@code APP_ADMIN_EMAIL} / {@code APP_ADMIN_PASSWORD} trebuie să fie prezent
 *       (fără default) pentru seed-ul adminului.</li>
 * </ul>
 *
 * <p>În profil de dezvoltare (fără profil activ sau profil {@code dev}), dacă
 * {@code JWT_SECRET} lipsește, se injectează cheia de dezvoltare locală printr-un
 * property source cu prioritate minimă (variabila de environment reală câștigă mereu).
 */
public class ProdFailFastGuard implements EnvironmentPostProcessor {

    /** Cheia de dezvoltare locală — acceptată doar în afara profilului prod. */
    static final String DEV_JWT_SECRET = "cheie-secreta-dev-rezervari-sport-usv-minim-32-caractere-2026";
    static final String DEV_ADMIN_EMAIL = "admin@usv.ro";
    static final String DEV_ADMIN_PASSWORD = "AdminUSV2026!";

    private static final String PROP_PROFILES = "spring.profiles.active";
    private static final String PROP_JWT_SECRET = "JWT_SECRET";
    private static final String PROP_ADMIN_EMAIL = "APP_ADMIN_EMAIL";
    private static final String PROP_ADMIN_PASSWORD = "APP_ADMIN_PASSWORD";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        applyTo(environment);
    }

    /**
     * Aplică guard-ul pe un environment — apelată și din {@code AppApplication.main}
     * printr-un context initializer, pentru că în jar-ul împachetat fișierul
     * {@code META-INF/spring/*.imports} nu este vizibil classloader-ului aplicației.
     */
    public static void applyTo(ConfigurableEnvironment environment) {
        boolean prod = isProd(environment);
        String jwtSecret = rawValue(environment, PROP_JWT_SECRET);

        if (prod) {
            if (isMissing(jwtSecret) || DEV_JWT_SECRET.equals(jwtSecret)) {
                throw new IllegalStateException(
                        "Refuz pornirea în profil 'prod' fără JWT_SECRET valid: setați variabila de "
                                + "environment JWT_SECRET (minim 32 caractere, secretă, nu cheia de dev).");
            }
            String adminEmail = rawValue(environment, PROP_ADMIN_EMAIL);
            String adminPassword = rawValue(environment, PROP_ADMIN_PASSWORD);
            if (isMissing(adminEmail) || isMissing(adminPassword)
                    || DEV_ADMIN_PASSWORD.equals(adminPassword)) {
                throw new IllegalStateException(
                        "Refuz pornirea în profil 'prod' fără cont admin configurat: setați variabilele de "
                                + "environment APP_ADMIN_EMAIL și APP_ADMIN_PASSWORD (fără valoare default).");
            }
            return;
        }

        // Dev/local: fără JWT_SECRET în env (sau valoare neexpandată de ex. podman-compose),
        // injectăm cheia de dev cu prioritate maximă — doar când lipsește efectiv.
        if (isMissing(jwtSecret) || DEV_JWT_SECRET.equals(jwtSecret)) {
            Map<String, Object> defaults = new HashMap<>();
            defaults.put(PROP_JWT_SECRET, DEV_JWT_SECRET);
            environment.getPropertySources().addFirst(new MapPropertySource("devJwtSecretFallback", defaults));
        }
    }

    /**
     * Citește valoarea brută din system environment (fără rezolvare de placeholdere),
     * apoi din celelalte surse. podman-compose poate transmite literal `${VAR}` când
     * variabila nu e setată — asta trebuie tratat ca „lipsă”.
     */
    private static String rawValue(ConfigurableEnvironment environment, String name) {
        if (environment.getPropertySources().contains(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME)) {
            Object raw = environment.getPropertySources()
                    .get(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME)
                    .getProperty(name);
            if (raw != null) {
                return raw.toString();
            }
        }
        try {
            return environment.getProperty(name);
        } catch (RuntimeException placeholderError) {
            return null;
        }
    }

    private static boolean isMissing(String value) {
        return value == null || value.isBlank() || (value.startsWith("${") && value.endsWith("}"));
    }

    private static boolean isProd(ConfigurableEnvironment environment) {
        String profiles = environment.getProperty(PROP_PROFILES);
        if (profiles == null) {
            // și prin system environment (SPRING_PROFILES_ACTIVE=prod)
            profiles = System.getenv("SPRING_PROFILES_ACTIVE");
        }
        return profiles != null
                && Arrays.stream(profiles.split(","))
                .map(String::trim)
                .anyMatch(p -> p.equalsIgnoreCase("prod") || p.equalsIgnoreCase("production"));
    }

}
