package com.hua.mygov.govapp.core.model.enums;

/**
 * Κατάσταση της ασύγχρονης αποστολής του κωδικού επαλήθευσης (USERS.email_delivery).
 * Γράφεται QUEUED μέσα στη συναλλαγή της εγγραφής και ενημερώνεται από τον
 * {@code VerificationEmailListener} όταν απαντήσει το Gmail.
 */
public enum EmailDeliveryStatus {
    /** Ο κωδικός δημιουργήθηκε· η αποστολή περιμένει ή τρέχει στο παρασκήνιο. */
    QUEUED,
    /** Το Gmail επιβεβαίωσε την αποστολή. */
    SENT,
    /** Timeout: το email ΜΠΟΡΕΙ να έχει σταλεί (Θέμα 6: χαμένη απάντηση). Καμία αυτόματη επανάληψη. */
    UNCERTAIN,
    /** Σίγουρη αποτυχία (5xx, offline, απόρριψη): ο χρήστης ζητά νέο κωδικό. */
    NOT_SENT
}
