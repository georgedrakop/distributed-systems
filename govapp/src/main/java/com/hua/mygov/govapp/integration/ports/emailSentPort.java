package com.hua.mygov.govapp.integration.ports;

import org.apache.commons.validator.routines.EmailValidator;

/**
 * Port αποστολής email (POST στο Gmail μέσω του adapter).
 * Ελέγχει μόνο τη μορφή των δεδομένων. Η παραδοσιμότητα της διεύθυνσης (GET στο AbstractAPI) ελέγχεται
 * ΜΙΑ φορά, στο {@code AuthService.register}, πριν δημιουργηθεί ο λογαριασμός· δεύτερος έλεγχος εδώ
 * διπλασίαζε την αναμονή και τις κλήσεις στο εξωτερικό API.
 */
public abstract class emailSentPort {

    private static final EmailValidator EMAIL_VALIDATOR = EmailValidator.getInstance();

    public final void sendEmail(String email, int verificationCode) {
        validate(email, verificationCode);
        doSendEmail(email.trim(), verificationCode);
    }

    private static void validate(String email, int verificationCode) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Το email δεν μπορεί να είναι κενό");
        }
        if (!EMAIL_VALIDATOR.isValid(email.trim())) {
            throw new IllegalArgumentException("Μη έγκυρη μορφή email: " + email);
        }
        if (verificationCode <= 0) {
            throw new IllegalArgumentException("Μη έγκυρος κωδικός επαλήθευσης");
        }
    }

    protected abstract void doSendEmail(String email, int verificationCode);
}
