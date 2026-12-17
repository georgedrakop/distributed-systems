package com.hua.mygov.govapp.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * Beans που χρειάζονται τα services.
 * <p>
 * Ο RestTemplate (με τα timeouts) ορίζεται στη RestApiClientConfig, ο PasswordEncoder στη SecurityConfig και το
 * {@code @EnableScheduling} στη SchedulingConfig· εδώ ΔΕΝ ξαναορίζονται (ένας bean ανά τύπο/όνομα).
 */
@Configuration
public class AppConfig {

    /**
     * Ρολόι με τη ζώνη ώρας του δήμου. Τα services το χρησιμοποιούν αντί για now(), ώστε τα tests να
     * ελέγχουν προθεσμίες και ραντεβού με σταθερή ώρα.
     */
    @Bean
    public Clock clock(@Value("${app.zone:Europe/Athens}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }
}
