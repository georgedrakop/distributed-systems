package com.hua.mygov.govapp.integration.adapters.email;

import com.hua.mygov.govapp.integration.ports.emailSentPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import com.hua.mygov.govapp.integration.ports.EmailVerificationPort;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

@Component
public class Gmail extends emailSentPort {

    private final RestTemplate restTemplate;

    @Value("${GOOGLE_CLIENT_ID}")
    private String clientId;

    @Value("${GOOGLE_CLIENT_SECRET}")
    private String clientSecret;

    @Value("${GOOGLE_REFRESH_TOKEN}")
    private String refreshToken;

    // Caching access token
    private String cachedAccessToken;
    private long expTime = 0;

    public Gmail(RestTemplate restTemplate, EmailVerificationPort emailVerificationPort) {
        super(emailVerificationPort);   // ← υποχρεωτικό
        this.restTemplate = restTemplate;
    }

    private String fetchAccessToken() {
        if (cachedAccessToken != null && expTime > System.currentTimeMillis()) {
            return cachedAccessToken;
        }

        String tokenUrl = "https://oauth2.googleapis.com/token";

        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("client_id", clientId);
        body.add("client_secret", clientSecret);
        body.add("refresh_token", refreshToken);
        body.add("grant_type", "refresh_token");

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        HttpEntity<MultiValueMap<String, String>> request = new HttpEntity<>(body, headers);

        try {
            ResponseEntity<Map> response = restTemplate.postForEntity(tokenUrl, request, Map.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                Map<String, Object> responseBody = response.getBody();
                String accessToken = (String) responseBody.get("access_token");
                Integer expIn = (Integer) responseBody.get("expires_in");

                if (accessToken != null && expIn != null) {
                    this.cachedAccessToken = accessToken;
                    this.expTime = System.currentTimeMillis() + (expIn - 60) * 1000L;
                    return accessToken;
                }
            }
            throw new RuntimeException("Δεν λάβαμε access token από την Google");
        } catch (Exception e) {
            throw new RuntimeException("Αποτυχία λήψης access token", e);
        }
    }

    @Override
    protected void doSendEmail(String email, int verificationCode) {
        String message = "To: " + email + "\r\n" +
                "Subject: Επιβεβαίωση Εγγραφής MyCityGov\r\n" +
                "Content-Type: text/plain; charset=UTF-8\r\n\r\n" +
                "Ο κωδικός επαλήθευσης σας είναι: " + verificationCode + "\r\n";

        String encodedMessage = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(message.getBytes(StandardCharsets.UTF_8));

        String json = "{\"raw\": \"" + encodedMessage + "\"}";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(fetchAccessToken());

        HttpEntity<String> requestEntity = new HttpEntity<>(json, headers);
        String gmailUrl = "https://gmail.googleapis.com/gmail/v1/users/me/messages/send";

        try {
            ResponseEntity<String> response = restTemplate.postForEntity(gmailUrl, requestEntity, String.class);
            System.out.println("Επιτυχής αποστολή email status code: " + response.getStatusCode());
        } catch (HttpStatusCodeException e) {
            System.err.println("Αποτυχία statusCode: " + e.getStatusCode());
            System.err.println("Λεπτομέρειες από Google: " + e.getResponseBodyAsString());
            throw new RuntimeException("Αποτυχία αποστολής email. Ελέγξτε τη διεύθυνση και δοκιμάστε ξανά.", e);
        } catch (Exception e) {
            throw new RuntimeException("Αποτυχία αποστολής email. Ελέγξτε τη διεύθυνση και δοκιμάστε ξανά.", e);
        }
    }
}