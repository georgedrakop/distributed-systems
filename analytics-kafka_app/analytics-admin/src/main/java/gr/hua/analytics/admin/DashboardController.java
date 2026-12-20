package gr.hua.analytics.admin;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Σερβίρει την αρχική σελίδα του admin και ανοίγει τη σύνδεση SSE
 * από την οποία ο browser λαμβάνει τις επόμενες ενημερώσεις.
 */
@Controller
public class DashboardController {

    private final DashboardView view;
    private final DashboardStream stream;

    public DashboardController(DashboardView view, DashboardStream stream) {
        this.view = view;
        this.stream = stream;
    }

    @GetMapping("/admin")
    public String dashboard(Model model) {
        model.addAllAttributes(this.view.model());
        return "dashboard";
    }

    @GetMapping(path = "/admin/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return this.stream.subscribe();
    }
}
