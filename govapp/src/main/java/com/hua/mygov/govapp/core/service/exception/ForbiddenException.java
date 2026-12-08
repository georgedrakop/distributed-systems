package com.hua.mygov.govapp.core.service.exception;

/**
 * -> 403. Π.χ. υπάλληλος σε αίτημα άλλου τμήματος, ή ρόλος χωρίς δικαίωμα.
 */
public class ForbiddenException extends RuntimeException {
    public ForbiddenException(String message) {
        super(message);
    }
}
