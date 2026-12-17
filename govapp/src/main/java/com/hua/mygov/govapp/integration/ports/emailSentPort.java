package com.hua.mygov.govapp.integration.ports;

import org.apache.commons.validator.routines.EmailValidator;

public abstract class emailSentPort {

    private static final EmailValidator EMAIL_VALIDATOR = EmailValidator.getInstance();

    private final EmailVerificationPort emailVerificationPort;

    protected emailSentPort(EmailVerificationPort emailVerificationPort) {
        this.emailVerificationPort = emailVerificationPort;
    }

    public final void sendEmail(String email, int verificationCode) {
        validate(email, verificationCode);
        doSendEmail(email, verificationCode);
    }

    private void validate(String email, int verificationCode) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Το email δεν μπορεί να είναι κενό");
        }

        String trimmed = email.trim();

        if (!EMAIL_VALIDATOR.isValid(trimmed)) {
            throw new IllegalArgumentException("Μη έγκυρη μορφή email: " + email);
        }

        if (verificationCode <= 0) {
            throw new IllegalArgumentException("Μη έγκυρος κωδικός επαλήθευσης");
        }

        if (!emailVerificationPort.isDeliverable(trimmed)) {
            throw new IllegalArgumentException(
                    "Το email δεν φαίνεται να υπάρχει ή δεν μπορεί να παραδοθεί. Δοκιμάστε άλλο."
            );
        }
    }

    protected abstract void doSendEmail(String email, int verificationCode);
}