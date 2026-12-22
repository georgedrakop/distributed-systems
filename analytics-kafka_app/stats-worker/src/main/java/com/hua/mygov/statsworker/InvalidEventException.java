package com.hua.mygov.statsworker;

/**
 * Το μήνυμα δεν είναι έγκυρο γεγονός (όχι JSON, άγνωστη έκδοση ή τύπος, λείπουν πεδία). Δεν ξαναδοκιμάζεται:
 * όσες φορές κι αν διαβαστεί θα αποτύχει, οπότε πηγαίνει κατευθείαν στο Dead Letter Topic.
 */
public class InvalidEventException extends RuntimeException {

    public InvalidEventException(String message) {
        super(message);
    }

    public InvalidEventException(String message, Throwable cause) {
        super(message, cause);
    }
}
