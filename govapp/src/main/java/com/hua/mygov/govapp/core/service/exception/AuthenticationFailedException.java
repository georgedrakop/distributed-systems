package com.hua.mygov.govapp.core.service.exception;

/**
 * -> 401. Ίδιο μήνυμα για λάθος email, λάθος κωδικό ή μη ενεργό λογαριασμό (FR-02, NFR-03).
 */
public class AuthenticationFailedException extends RuntimeException {
    public static final String MESSAGE = "Λανθασμένα στοιχεία σύνδεσης.";

    public AuthenticationFailedException() {
        super(MESSAGE);
    }
}
