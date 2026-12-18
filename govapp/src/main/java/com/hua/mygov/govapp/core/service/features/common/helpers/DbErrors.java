package com.hua.mygov.govapp.core.service.features.common.helpers;

import org.hibernate.exception.ConstraintViolationException;

import java.sql.SQLException;
import java.util.Locale;

/**
 * Αναγνώριση ποιο constraint της βάσης παραβιάστηκε, ώστε το service να μεταφράσει το σφάλμα
 * σε επιχειρησιακό αποτέλεσμα (π.χ. 23P01 exclusion -> 409, UNIQUE πρωτοκόλλου -> νέα προσπάθεια).
 */
public final class DbErrors {

    /** PostgreSQL SQLSTATE για exclusion_violation. */
    public static final String EXCLUSION_VIOLATION = "23P01";
    /** PostgreSQL SQLSTATE για unique_violation. */
    public static final String UNIQUE_VIOLATION = "23505";

    private DbErrors() {
    }

    /**
     * true αν παραβιάστηκε το constraint με αυτό το όνομα.
     * Πρώτα από το δομημένο πεδίο {@link ConstraintViolationException#getConstraintName()} του Hibernate (το
     * όνομα που επιστρέφει η PostgreSQL, ανεξάρτητα από τη διατύπωση του μηνύματος)· αν δεν βρεθεί εκεί, από το
     * κείμενο του σφάλματος ως εφεδρεία.
     */
    public static boolean violates(Throwable error, String constraintName) {
        String needle = constraintName.toLowerCase(Locale.ROOT);
        Throwable t = error;
        int depth = 0;
        while (t != null && depth++ < 20) {
            if (t instanceof ConstraintViolationException cve && cve.getConstraintName() != null
                    && cve.getConstraintName().toLowerCase(Locale.ROOT).endsWith(needle)) {
                return true; // endsWith: ο dialect μπορεί να προσθέσει schema/πίνακα μπροστά
            }
            if (t.getCause() == t) {
                break;
            }
            t = t.getCause();
        }
        return messageMentions(error, needle);
    }

    private static boolean messageMentions(Throwable error, String needle) {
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
    public static boolean hasSqlState(Throwable error, String sqlState) {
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
