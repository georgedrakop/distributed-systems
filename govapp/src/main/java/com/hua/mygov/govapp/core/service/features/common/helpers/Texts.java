package com.hua.mygov.govapp.core.service.features.common.helpers;

/**
 * Κοινοί έλεγχοι κειμένων εισόδου για όλα τα services.
 * <p>
 * Το {@link #trimToNull} ήταν πανομοιότυπη ιδιωτική μέθοδος στο RequestService και στο AdminService.
 */
public final class Texts {

    private Texts() {
    }

    /** null ή κενό μετά το trim -> null. */
    public static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
