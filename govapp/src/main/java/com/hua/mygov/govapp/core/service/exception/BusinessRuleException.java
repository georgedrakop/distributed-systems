package com.hua.mygov.govapp.core.service.exception;

/**
 * -> 400. Παραβίαση επιχειρησιακού κανόνα ή άκυρη είσοδος που ελέγχεται στο service
 * (π.χ. απόρριψη χωρίς αιτιολογία, slot στο παρελθόν, ελλιπή δικαιολογητικά, μη παραδόσιμο email).
 */
public class BusinessRuleException extends RuntimeException {
    public BusinessRuleException(String message) {
        super(message);
    }
}
