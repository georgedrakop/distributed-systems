package com.hua.mygov.govapp.core.service.features.admin;

import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.features.common.helpers.Texts;

/**
 * Έλεγχος υποχρεωτικών πεδίων στις φόρμες του Admin (όριο 200 χαρακτήρων). Ήταν ιδιωτική μέθοδος του AdminService.
 * <p>
 * Δεν συγχωνεύεται με το {@code ReportService.required}: εκείνο έχει άλλο κείμενο μηνύματος και άλλο όριο.
 */
final class AdminInputs {

    private AdminInputs() {
    }

    static String required(String value, String field) {
        String v = Texts.trimToNull(value);
        if (v == null) {
            throw new BusinessRuleException(field + " είναι υποχρεωτικό.");
        }
        if (v.length() > 200) {
            throw new BusinessRuleException(field + " υπερβαίνει τους 200 χαρακτήρες.");
        }
        return v;
    }
}
