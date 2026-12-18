package com.hua.mygov.govapp.core.service.features.request;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * UC-17 / BR-06: περιοδικός έλεγχος προθεσμιών. Τρέχει μέσα στη διεργασία της εφαρμογής (ενότητα 5.5).
 * Σε scale-out πρέπει να εκτελείται σε ένα μόνο instance (π.χ. ShedLock, ενότητα 11). Η ενημέρωση είναι
 * idempotent (σημειώνει μόνο όσα δεν είναι ήδη overdue), οπότε διπλή εκτέλεση δεν χαλά δεδομένα.
 */
@Component
public class OverdueScheduler {

    private static final Logger log = LoggerFactory.getLogger(OverdueScheduler.class);

    private final RequestService requestService;

    public OverdueScheduler(RequestService requestService) {
        this.requestService = requestService;
    }

    @Scheduled(cron = "${app.overdue.cron:0 0 * * * *}") // κάθε ώρα
    public void markOverdue() {
        int marked = requestService.markOverdueApplications();
        if (marked > 0) {
            log.info("Σημειώθηκαν {} εκπρόθεσμα αιτήματα", marked);
        }
    }
}
