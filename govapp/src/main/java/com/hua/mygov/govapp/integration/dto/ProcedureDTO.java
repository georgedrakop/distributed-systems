package com.hua.mygov.govapp.integration.dto;

import java.util.List;

/**
 * Διαδικασία του MITOS όπως τη χρειάζεται η εφαρμογή (ενότητα 6.2).
 * Ο MitosAdapter χαρτογραφεί το JSON (data.id, data.uuid, data.title.el/en, data.metadata...) σε αυτό.
 *
 * @param evidences        από metadata.process_evidences, αν υπάρχει (κενή λίστα αλλιώς)
 * @param evidencesSummary από metadata.glance.evidences.value (π.χ. "Δεν απαιτούνται")
 * @param deadlineDuration ISO-8601 διάρκεια από metadata.process.deadline_duration (π.χ. "P10D")
 */
public record ProcedureDTO(String id,
                           String uuid,
                           String titleEl,
                           String titleEn,
                           String description,
                           String deadlineDuration,
                           String evidencesSummary,
                           List<Evidence> evidences) {

    public record Evidence(String type, String description) {
    }
}
