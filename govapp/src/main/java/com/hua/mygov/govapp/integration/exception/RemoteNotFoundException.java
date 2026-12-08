package com.hua.mygov.govapp.integration.exception;

/**
 * Η εξωτερική υπηρεσία απάντησε 404 (π.χ. άγνωστος κωδικός MITOS). Είναι business αποτέλεσμα, όχι βλάβη.
 */
public class RemoteNotFoundException extends RemoteRejectedException {
    public RemoteNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}
