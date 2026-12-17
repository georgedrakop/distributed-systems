package com.hua.mygov.govapp.config;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

/**
 * Ο κοινός RestTemplate των εξωτερικών κλήσεων (MITOS, AbstractAPI, Gmail).
 * <p>
 * Πίνακας 11 / B8α: ρητά timeouts σε ΕΝΑ σημείο, από το {@code application.yaml}:
 * <ul>
 *   <li>{@code app.http.connect-timeout} (2 s): χρόνος για να ανοίξει η σύνδεση TCP/TLS·</li>
 *   <li>{@code app.http.read-timeout} (5 s): μέγιστη αναμονή απάντησης μετά τη σύνδεση.</li>
 * </ul>
 * Η συμπεριφορά σε αργή απάντηση ελέγχεται με WireMock στο {@code ExternalApiTimeoutTest}.
 */
@Configuration
public class RestApiClientConfig {

    @Bean
    public RestTemplate restTemplate(@Value("${app.http.connect-timeout:PT2S}") final Duration connectTimeout,
                                     @Value("${app.http.read-timeout:PT5S}") final Duration readTimeout) {
        return withTimeouts(connectTimeout, readTimeout);
    }

    /** Ίδια κατασκευή με το bean· τη χρησιμοποιούν και τα tests, ώστε να ελέγχουν τον ίδιο client. */
    public static RestTemplate withTimeouts(final Duration connectTimeout, final Duration readTimeout) {
        if (connectTimeout == null || connectTimeout.isNegative() || connectTimeout.isZero()) {
            throw new IllegalArgumentException("app.http.connect-timeout πρέπει να είναι θετικό");
        }
        if (readTimeout == null || readTimeout.isNegative() || readTimeout.isZero()) {
            throw new IllegalArgumentException("app.http.read-timeout πρέπει να είναι θετικό");
        }
        final SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        return new RestTemplate(factory);
    }
}
