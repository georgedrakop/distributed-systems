package com.hua.mygov.govapp.core.service;

import java.sql.SQLException;
import java.util.Locale;

/**
 * Αναγνώριση ποιο constraint της βάσης παραβιάστηκε, ώστε το service να μεταφράσει το σφάλμα
 * σε επιχειρησιακό αποτέλεσμα (π.χ. 23P01 exclusion -> 409, UNIQUE πρωτοκόλλου -> νέα προσπάθεια).
 */
final class DbErrors {

    /** PostgreSQL SQLSTATE για exclusion_violation. */
    static final String EXCLUSION_VIOLATION = "23P01";
    /** PostgreSQL SQLSTATE για unique_violation. */
    static final String UNIQUE_VIOLATION = "23505";

    private DbErrors() {
    }

    /** true αν κάποια αιτία της εξαίρεσης αναφέρει το όνομα του constraint. */
    static boolean violates(Throwable error, String constraintName) {
        String needle = constraintName.toLowerCase(Locale.ROOT);
        Throwable t = error;
        int depth = 0;
        while (t != null && depth++ < 20) {
            String message = t.getMessage();
            if (message != null && message.toLowerCase(Locale.ROOT).contains(needle)) {
                return true;
            }
            if (t.getCause() == t) {
                break;
            }
            t = t.getCause();
        }
        return false;
    }

    /** true αν κάποια αιτία είναι SQLException με το συγκεκριμένο SQLSTATE. */
    static boolean hasSqlState(Throwable error, String sqlState) {
        Throwable t = error;
        int depth = 0;
        while (t != null && depth++ < 20) {
            if (t instanceof SQLException sql && sqlState.equals(sql.getSQLState())) {
                return true;
            }
            if (t.getCause() == t) {
                break;
            }
            t = t.getCause();
        }
        return false;
    }
}
