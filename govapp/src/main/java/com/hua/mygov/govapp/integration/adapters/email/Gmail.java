package com.hua.mygov.govapp.integration.adapters.email;

import com.hua.mygov.govapp.integration.ports.emailSentPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpEntity;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import java.util.Base64;
import java.util.Map;

@Component
public class Gmail implements emailSentPort {
    private  final  RestTemplate restTemplate;
    @Value("${GOOGLE_CLIENT_ID}")
    private String clientId;
    @Value("${GOOGLE_CLIENT_SECRET}")
    private String clientSecret;
    @Value("${GOOGLE_REFRESH_TOKEN}")
    private  String  refreshToken;
    //caching   το   refresh  token   ανανεωνεται  ανα  3598  sec
    private  String  CashedaccessToken;
    private  long  expTime=0;
    public Gmail(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }
    //Google api   εχει   access  token   που  κανει   refresh  ανα  κατι  δευτερολεπτα  ετσι  η μεθοδος  αυτη  θα  το  ζηταει  για αυτο δεν  εχουμε  access  toekn  στο  env
    //καλειται  εσωτερικα
    private String Fetch_Access_Token(){
        if (CashedaccessToken!=null && expTime>System.currentTimeMillis()){
            return CashedaccessToken;
        }
        String tokenUrl = "https://oauth2.googleapis.com/token";
        //Map  ευκολια  για να  ευκολια  στιν  χειρισμο τoυ  response   της Google
        // MultiValueMap για  ευκολια  στο  restTemplate   linked   για  να μεινουν  με  την  σειρα  που  τα βαλαμε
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
                    this.CashedaccessToken = accessToken;
                    //βγαζουμε  60  για  ασφαλεια  (exptime   ειναι   long)
                    this.expTime = System.currentTimeMillis() + (expIn - 60) * 1000L;
                    return accessToken;
                }
            }
            throw new RuntimeException("Δεν λάβαμε  access  token");
        } catch (Exception e) {
            System.err.println("Αποτυχία λήψης access  token:" + e.getMessage());
            throw new RuntimeException("Αποτυχία λήψης access token", e);
        }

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
        String accessToken = Fetch_Access_Token();
        headers.setBearerAuth(accessToken);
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
