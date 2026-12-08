package com.hua.mygov.govapp.config;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;

/**
 * Beans που χρειάζονται τα services.
 * <p>
 * Ο RestTemplate ορίζεται στη RestApiClientConfig, ο PasswordEncoder στη SecurityConfig και το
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

    /**
     * Πίνακας 11 / B8α: ρητά timeouts (connect 2 s, read 5 s) σε όλες τις εξωτερικές κλήσεις
     * (MITOS, AbstractAPI, Gmail). Εφαρμόζονται στον κοινό RestTemplate της RestApiClientConfig μόλις
     * δημιουργηθούν όλα τα beans, ώστε να ισχύουν ό,τι κι αν ορίζει εκείνη η κλάση.
     */
    @Bean
    public SmartInitializingSingleton restTemplateTimeouts(
            RestTemplate restTemplate,
            @Value("${app.http.connect-timeout:PT2S}") Duration connectTimeout,
            @Value("${app.http.read-timeout:PT5S}") Duration readTimeout) {
        return () -> {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(connectTimeout);
            factory.setReadTimeout(readTimeout);
            restTemplate.setRequestFactory(factory);
        };
    }
}
