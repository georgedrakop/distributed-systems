package com.hua.mygov.govapp.integration.exception;

/**
 * Η απάντηση δεν τηρεί το συμβόλαιο (μη έγκυρο JSON, λείπουν id ή τίτλος). ΠΑ-11, T23.
 * Τα δεδομένα δεν χρησιμοποιούνται.
 */
public class RemoteContractException extends RuntimeException {
    public RemoteContractException(String message, Throwable cause) {
        super(message, cause);
    }
}
