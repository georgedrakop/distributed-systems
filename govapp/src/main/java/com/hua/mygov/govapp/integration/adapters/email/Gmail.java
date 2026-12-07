package com.hua.mygov.govapp.integration.adapters.email;

import com.hua.mygov.govapp.integration.exception.RemoteRejectedException;
import com.hua.mygov.govapp.integration.exception.RemoteUncertainException;
import com.hua.mygov.govapp.integration.exception.RemoteUnavailableException;
import com.hua.mygov.govapp.integration.ports.EmailVerificationPort;
import com.hua.mygov.govapp.integration.ports.emailSentPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

@Component
public class Gmail extends emailSentPort {
    private static final Logger log = LoggerFactory.getLogger(Gmail.class);
    private static final String tokenUrl = "https://oauth2.googleapis.com/token";
    private static final String GmailUrl = "https://gmail.googleapis.com/gmail/v1/users/me/messages/send";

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
        super(emailVerificationPort);
        this.restTemplate = restTemplate;
    }

    private synchronized  String fetchAccessToken() {
        if (cachedAccessToken != null && expTime > System.currentTimeMillis()) {
            return cachedAccessToken;
        }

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
            Map<String, Object> responseBody = response.getBody();

            if (responseBody != null
                    && responseBody.get("access_token") != null
                    && responseBody.get("expires_in") != null) {
                String accessToken = (String) responseBody.get("access_token");
                int expIn = ((Number) responseBody.get("expires_in")).intValue();
                this.cachedAccessToken = accessToken;
                this.expTime = System.currentTimeMillis() + (expIn - 60) * 1000L;
                return accessToken;
            }
            throw new RemoteUnavailableException("Η Google δεν επέστρεψε access token", null);

        } catch (ResourceAccessException e) {
            log.warn("Timeout στη λήψη access token από Google");
            throw new RemoteUnavailableException("Η Google δεν απάντησε εγκαίρως. Δοκιμάστε ξανά.", e);
        } catch (HttpServerErrorException e) {
            log.warn("Google token 5xx: {}", e.getStatusCode());
            throw new RemoteUnavailableException("Η υπηρεσία της Google δεν είναι διαθέσιμη.", e);
        } catch (HttpClientErrorException e) {
            log.error("Google token 4xx: {} {}", e.getStatusCode(), e.getResponseBodyAsString());
            throw new RemoteRejectedException("Μη έγκυρα στοιχεία Google OAuth2.", e);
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

        HttpEntity<String> requestEntity = new HttpEntity<>(json, headers);        try {
            ResponseEntity<String> response = restTemplate.postForEntity(GmailUrl, requestEntity, String.class);
            log.info("Email στάλθηκε, status {}", response.getStatusCode());

        } catch (ResourceAccessException e) {
            // Timeout: το email ΜΠΟΡΕΙ να στάλθηκε -> ΔΕΝ ξαναστέλνουμε αυτόματα
            log.warn("Timeout στο Gmail: άγνωστο αν στάλθηκε το email");
            throw new RemoteUncertainException(
                    "Δεν είναι βέβαιο αν στάλθηκε το email. Ελέγξτε τα εισερχόμενα ή ζητήστε νέο κωδικό.", e);
        } catch (HttpServerErrorException e) {
            log.warn("Gmail 5xx: {}", e.getStatusCode());
            throw new RemoteUnavailableException(
                    "Η υπηρεσία email δεν είναι διαθέσιμη. Δοκιμάστε ξανά σε λίγο.", e);
        } catch (HttpClientErrorException e) {
            log.error("Gmail 4xx: {} {}", e.getStatusCode(), e.getResponseBodyAsString());
            throw new RemoteRejectedException(
                    "Η αποστολή email απορρίφθηκε. Ελέγξτε τη διεύθυνση.", e);
        }
    }
}