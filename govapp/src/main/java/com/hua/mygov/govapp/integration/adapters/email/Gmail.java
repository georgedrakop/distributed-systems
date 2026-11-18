package com.hua.mygov.govapp.integration.adapters.email;

import com.hua.mygov.govapp.integration.ports.emailSentPort;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpEntity;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import java.util.Base64;

@Component
public class Gmail implements emailSentPort {
    private  final  RestTemplate restTemplate;
    public Gmail(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    @Override
    public void sendEmail(String email, int verificationCode) {
        // Δημιουργια  MIME (Multipurpose Internet Mail Extensions)
        String message="To:"+email+"\r\n"+
                "Subject: Επιβεβαίωση Εγγραφής MyCityGov\r\n"+
                "Content-Type: text/plain; charset=UTF-8\r\n\r\n"+
                "Ο κωδικός  επαλήθευσης σας  ειναι: "+verificationCode+"\r\n";
        //encoding   για   rest api  google
        String enocodedMessage=Base64.getUrlEncoder().withoutPadding().encodeToString(message.getBytes(StandardCharsets.UTF_8));
        //json body  με βάση την  Google
        String json="{\"raw\": \"" + enocodedMessage + "\"}";
        //Ρύθμιση Headers  Content-Type
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        //OAuth 2.0 Token
        String accessToken = "YOUR_OAUTH2_ACCESS_TOKEN_HERE";
        HttpEntity<String> requestEntity = new HttpEntity<>(json, headers);
        // gmail api  URL  για  αποστολή email
        String gmailUrl = "https://gmail.googleapis.com/gmail/v1/users/me/messages/send";
        try {
            //Κλήση Post
            ResponseEntity<String> response = restTemplate.postForEntity(gmailUrl, requestEntity, String.class);
            System.out.println("Επιτυχής αποστολή email status code:" + response.getStatusCode());
        } catch (org.springframework.web.client.HttpStatusCodeException e){
            System.err.println(" Αποτυχία  statusCode: " + e.getStatusCode());
            System.err.println("Λεπτομέρειες σφάλματος από Google: "+ e.getResponseBodyAsString());
        } catch (Exception e) {
            System.err.println("Αποτυχία αποστολής email μέσω Gmail API: " + e.getMessage());
        }
    }
}
