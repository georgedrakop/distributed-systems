package gr.hua.analytics.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Σερβίρει το script που εμφανίζει το όνομα του επισκέπτη και στέλνει την προβολή στο API.
 * Στην πρώτη επίσκεψη η ίδια HTTP απόκριση ορίζει και το cookie που θα συνοδεύει το αίτημα καταγραφής.
 */
@RestController
public class AnalyticsScriptController {

    private final VisitorNames names;
    private final ObjectMapper json;

    public AnalyticsScriptController(VisitorNames names, ObjectMapper json) {
        this.names = names;
        this.json = json;
    }

    @GetMapping(path = "/analytics.js", produces = "application/javascript;charset=UTF-8")
    public ResponseEntity<String> script(@CookieValue(name = "visitorId", required = false) String cookie)
            throws JsonProcessingException {
        var existing = this.names.read(cookie);
        String visitor = existing.orElseGet(this.names::create);
        // Το script περιέχει το όνομα αυτού του επισκέπτη, άρα η απόκριση είναι προσωπική.
        var response = ResponseEntity.ok().cacheControl(CacheControl.noStore());
        if (existing.isEmpty()) {
            var identity = ResponseCookie.from("visitorId", this.names.encode(visitor))
                    .httpOnly(true)
                    .secure(true)
                    .sameSite("Lax")
                    .path("/")
                    .maxAge(Duration.ofDays(7))
                    .build();
            response.header(HttpHeaders.SET_COOKIE, identity.toString());
        }

        return response.body(
                """
                (async function recordView(visitor) {
                    const label = document.getElementById("visitor-id");
                    if (label) {
                        label.textContent = visitor;
                    }

                    try {
                        const response = await fetch("/events", {
                            method: "POST",
                            credentials: "same-origin",
                            headers: { "Content-Type": "application/json" },
                            body: JSON.stringify({ type: "page_view" }),
                            keepalive: true
                        });
                        if (!response.ok) {
                            console.warn("Analytics HTTP", response.status);
                        }
                    } catch (error) {
                        console.warn("Analytics unavailable", error);
                    }
                })(%s);
                """
                        .formatted(this.json.writeValueAsString(visitor)));
    }
}
