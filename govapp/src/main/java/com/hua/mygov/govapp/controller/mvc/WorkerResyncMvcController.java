package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.events.SnapshotPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Κουμπί «Συγχρονισμός worker» της σελίδας διαχείρισης: στέλνει την τρέχουσα εικόνα της βάσης στον Kafka,
 * ώστε ο stats-worker να ξεκινήσει από τα σωστά νούμερα.
 */
@Controller
@RequestMapping("/admin/live")
@PreAuthorize("hasRole('ADMIN')")
@ConditionalOnProperty(name = "app.live.enabled", havingValue = "true", matchIfMissing = true)
public class WorkerResyncMvcController {

    private static final Logger LOG = LoggerFactory.getLogger(WorkerResyncMvcController.class);

    private final SnapshotPublisher snapshots;

    public WorkerResyncMvcController(final SnapshotPublisher snapshots) {
        if (snapshots == null) throw new NullPointerException();
        this.snapshots = snapshots;
    }

    @PostMapping("/resync")
    public String resync(final RedirectAttributes redirect) {
        try {
            int sent = this.snapshots.publishAll();
            redirect.addFlashAttribute("successMessage",
                    "Στάλθηκε η εικόνα " + sent + " τμημάτων στον stats-worker.");
        } catch (Exception e) {
            LOG.warn("Ο συγχρονισμός του worker απέτυχε: {}", e.toString());
            redirect.addFlashAttribute("errorMessage", "Ο Kafka δεν είναι διαθέσιμος. Δοκιμάστε ξανά σε λίγο.");
        }
        return "redirect:/admin#worker";
    }
}
