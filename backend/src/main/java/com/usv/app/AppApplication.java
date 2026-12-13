package com.usv.app;

import com.usv.app.config.ProdFailFastGuard;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;

import java.util.TimeZone;

@SpringBootApplication
public class AppApplication {

	/**
	 * Serviciile lucrează cu ora locală a României (LocalDateTime + Timestamp.valueOf), iar
	 * conexiunea JDBC are serverTimezone=Europe/Bucharest. Dacă JVM-ul rulează în alt fus
	 * (ex. UTC în container), driverul convertește ora și o decalează (+2/+3h).
	 */
	static final String APP_TIME_ZONE = "Europe/Bucharest";

	public static void main(String[] args) {
		TimeZone.setDefault(TimeZone.getTimeZone(APP_TIME_ZONE));
		SpringApplication app = new SpringApplication(AppApplication.class);
		// KAN-89: guard-ul fail-fast trebuie să ruleze și când aplicația pornește din
		// jar (unde fișierul META-INF/spring/*.imports nu e vizibil classloader-ului app).
		app.addInitializers((ApplicationContextInitializer<ConfigurableApplicationContext>) context ->
				ProdFailFastGuard.applyTo(context.getEnvironment()));
		app.run(args);
	}

}
