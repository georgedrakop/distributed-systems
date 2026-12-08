package com.hua.mygov.govapp.core.service.exception;

/**
 * -> 404. Χρησιμοποιείται και για ξένο ιδιωτικό στοιχείο (BR-03), ώστε να μην αποκαλύπτεται η ύπαρξή του.
 */
public class NotFoundException extends RuntimeException {
    public NotFoundException(String message) {
        super(message);
    }
}
