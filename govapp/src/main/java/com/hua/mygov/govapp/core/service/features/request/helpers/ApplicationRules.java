package com.hua.mygov.govapp.core.service.features.request.helpers;

import com.hua.mygov.govapp.core.model.entity.*;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;

/**
 * Κανόνες αιτήματος χωρίς εξαρτήσεις: BR-02 επιτρεπτές μεταβάσεις κατάστασης, και το αρμόδιο τμήμα ενός αιτήματος
 * (το τμήμα του τύπου του), που χρειάζεται ο έλεγχος αρμοδιότητας (403, T15).
 */
public final class ApplicationRules {

    private ApplicationRules() {
    }

    /** BR-02: πίνακας επιτρεπτών μεταβάσεων. Οι τελικές καταστάσεις δεν αλλάζουν. */
    public static boolean isAllowedTransition(Applicationstatus from, Applicationstatus to) {
        return from == Applicationstatus.PENDING
                && (to == Applicationstatus.APPROVED || to == Applicationstatus.REJECTED);
    }

    public static Long departmentOf(Application app) {
        return app.getApplicationtype().getDepartment().getId();
    }
}
