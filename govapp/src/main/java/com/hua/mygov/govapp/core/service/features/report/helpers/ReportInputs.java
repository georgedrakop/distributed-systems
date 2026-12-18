package com.hua.mygov.govapp.core.service.features.report.helpers;

import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;

/**
 * Έλεγχος υποχρεωτικών πεδίων στις φόρμες αναφοράς προβλήματος (UC-05) και στην αιτιολογία απόρριψης (BR-05).
 * <p>
 * Δεν συγχωνεύεται με το {@code AdminInputs.required}: εκείνο έχει άλλο κείμενο μηνύματος και σταθερό όριο 200.
 */
public final class ReportInputs {

    private ReportInputs() {
    }

    public static String required(String value, String field, int max) {
        String v = value == null ? null : value.trim();
        if (v == null || v.isEmpty()) {
            throw new BusinessRuleException(field + " είναι υποχρεωτικό πεδίο.");
        }
        if (v.length() > max) {
            throw new BusinessRuleException(field + " υπερβαίνει τους " + max + " χαρακτήρες.");
        }
        return v;
    }
}
