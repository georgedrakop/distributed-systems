package com.hua.mygov.govapp.integration.dto;

import java.util.List;

public record ProcedureDTO(String id,               // 6ψήφιος κωδικός διαδικασίας
                           String uuid,             // εναλλακτικό αναγνωριστικό του MITOS
                           String titleEl,          // τίτλος στα ελληνικά
                           String titleEn,          // τίτλος στα αγγλικά
                           String description,      // περιγραφή της διαδικασίας
                           String deadlineDuration, // προθεσμία, π.χ. "P10D" = 10 ημέρες
                           String evidencesSummary, // σύνοψη, π.χ. "Δεν απαιτούνται"
                           List<Evidence> evidences) {

    public record Evidence(String type, String description) {}
}
