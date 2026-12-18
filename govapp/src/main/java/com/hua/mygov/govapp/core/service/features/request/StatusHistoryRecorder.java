package com.hua.mygov.govapp.core.service.features.request;

import com.hua.mygov.govapp.core.model.entity.*;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.model.repository.*;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Καταγραφή αλλαγών κατάστασης αιτήματος (status_history). Κοινό για την υποβολή και την επεξεργασία από υπάλληλο.
 * Δεν ανοίγει δική του συναλλαγή: η εγγραφή ανήκει πάντα στη συναλλαγή που την καλεί, ώστε αλλαγή κατάστασης
 * και ιστορικό να είναι ατομικά (T17).
 */
@Component
public class StatusHistoryRecorder {

    private final StatusHistoryRepository historyRepository;

    public StatusHistoryRecorder(StatusHistoryRepository historyRepository) {
        this.historyRepository = historyRepository;
    }

    /** Μία εγγραφή status_history. Καλείται ΜΕΣΑ στη συναλλαγή του καλούντος (TX-1, TX-2, TX-5). */
    public void recordHistory(Application app, Applicationstatus from, Applicationstatus to, User by,
                               String reason, Instant at) {
        StatusHistory h = new StatusHistory();
        h.setApplication(app);
        h.setFromStatus(from);
        h.setToStatus(to);
        h.setChangedBy(by);
        h.setReason(reason);
        h.setChangedAt(at);
        historyRepository.save(h);
    }
}
