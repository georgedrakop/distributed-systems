package com.hua.mygov.govapp.core.service.features.auth.helpers;

import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import org.apache.commons.validator.routines.EmailValidator;

import java.util.Locale;

/**
 * Έλεγχοι εισόδου της εγγραφής πολίτη (UC-01) και κανονικοποίηση email. Καθαρές συναρτήσεις, χωρίς εξαρτήσεις.
 * Το {@link #MIN_PASSWORD_LENGTH} το χρησιμοποιεί και η δημιουργία λογαριασμού προσωπικού (ΠΑ-02).
 */
public final class RegistrationInputs {

    public static final int MIN_PASSWORD_LENGTH = 8;

    private RegistrationInputs() {
    }

    public static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    public static void validateRegistration(String username, String email, String password) {
        // Χωρίς '@', ώστε η σύνδεση "username ή email" να βρίσκει πάντα το πολύ έναν χρήστη
        if (username.isBlank() || username.length() > 50 || username.contains("@")) {
            throw new BusinessRuleException("Μη έγκυρο όνομα χρήστη.");
        }
        if (!EmailValidator.getInstance().isValid(email)) {
            throw new BusinessRuleException("Μη έγκυρη μορφή email.");
        }
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new BusinessRuleException("Ο κωδικός πρέπει να έχει τουλάχιστον " + MIN_PASSWORD_LENGTH + " χαρακτήρες.");
        }
    }
}
