package com.hua.mygov.govapp.integration.adapters.emailcheck;

import com.hua.mygov.govapp.integration.exception.RemoteRejectedException;
import com.hua.mygov.govapp.integration.exception.RemoteUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import com.hua.mygov.govapp.integration.ports.EmailVerificationPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;
import java.util.Map;

@Component
public class AbstractApiEmailVerifier implements EmailVerificationPort {

    private static final Logger log = LoggerFactory.getLogger(AbstractApiEmailVerifier.class);
    private static final int maxtries = 3; // 1 αρχική + 2 επαναλήψεις

    private final RestTemplate restTemplate;
    private final String apiKey;
    private final String baseUrl;

    /**
     * @param baseUrl προεπιλογή το πραγματικό AbstractAPI· ρυθμίζεται ώστε τα tests (WireMock) να το αντικαθιστούν
     */
    public AbstractApiEmailVerifier(
            RestTemplate restTemplate,
            @Value("${ABSTRACT_EMAIL_API_KEY}") String apiKey,
            @Value("${ABSTRACT_EMAIL_BASE_URL:https://emailvalidation.abstractapi.com/v1/}") String baseUrl
    ) {
        this.restTemplate = restTemplate;
        this.apiKey = apiKey;
        this.baseUrl = baseUrl;
    }

    @Override
    @SuppressWarnings("unchecked")
    public boolean isDeliverable(String email) {
        String url = UriComponentsBuilder
                .fromUriString(baseUrl)
                .queryParam("api_key", apiKey)
                .queryParam("email", email)
                .toUriString();
        RuntimeException last = null;

        for (int attempt = 1; attempt <= maxtries; attempt++) {
            try {
                Map<String, Object> body = restTemplate.getForObject(url, Map.class);
                if (body == null) {
                    return false;
                }
                // deliverability "DELIVERABLE" | "UNDELIVERABLE" | "RISKY" | "UNKNOWN"
                String deliverability = String.valueOf(body.get("deliverability"));
                // Δεχόμαστε μόνο deliverable
                return "DELIVERABLE".equalsIgnoreCase(deliverability);

            } catch (ResourceAccessException | HttpServerErrorException e) {
                // Timeout ή 5xx: το GET είναι ασφαλές να επαναληφθεί
                last = e;
                log.warn("AbstractAPI προσπάθεια {}/{} απέτυχε: {}", attempt, maxtries, e.getMessage());
                if (attempt < maxtries) {
                    sleep(200L * attempt); // 200 ms, 400 ms
                }
            } catch (HttpClientErrorException e) {
                // 4xx (π.χ. λάθος api_key): καμία επανάληψη
                log.error("AbstractAPI 4xx: {}", e.getStatusCode());
                throw new RemoteRejectedException("Η υπηρεσία επαλήθευσης email απέρριψε το αίτημα.", e);
            }
        }

        throw new RemoteUnavailableException(
                "Η επαλήθευση email δεν είναι διαθέσιμη. Δοκιμάστε ξανά αργότερα.", last);
    }
    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
