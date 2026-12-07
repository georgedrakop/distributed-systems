package com.hua.mygov.govapp.core.service.exception;

/**
 * -> 409. Email σε χρήση, επικαλυπτόμενο slot, μη επιτρεπτή μετάβαση, διπλό όνομα, ολοκληρωμένο αίτημα.
 */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }

    public ConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}
