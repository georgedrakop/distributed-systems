package com.hua.mygov.govapp.integration.adapters.emailcheck;

import com.hua.mygov.govapp.integration.ports.EmailVerificationPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;
import java.util.Map;

@Component
public class AbstractApiEmailVerifier implements EmailVerificationPort {

    private final RestTemplate restTemplate;
    private final String apiKey;

    public AbstractApiEmailVerifier(
            RestTemplate restTemplate,
            @Value("${ABSTRACT_EMAIL_API_KEY}") String apiKey
    ) {
        this.restTemplate = restTemplate;
        this.apiKey = apiKey;
    }

    @Override
    @SuppressWarnings("unchecked")
    public boolean isDeliverable(String email) {
        String url = UriComponentsBuilder
                .fromUriString("https://emailvalidation.abstractapi.com/v1/")
                .queryParam("api_key", apiKey)
                .queryParam("email", email)
                .toUriString();

        try {
            Map<String, Object> body = restTemplate.getForObject(url, Map.class);
            if (body == null) {
                return false;
            }

            // deliverability "DELIVERABLE" | "UNDELIVERABLE" | "RISKY" | "UNKNOWN"
            String deliverability = String.valueOf(body.get("deliverability"));

            // Δεχόμαστε μόνο deliverable
            return "DELIVERABLE".equalsIgnoreCase(deliverability);
        } catch (Exception e) {

            throw new RuntimeException("Αποτυχία επαλήθευσης email. Δοκιμάστε ξανά αργότερα.", e);
        }
    }
}
