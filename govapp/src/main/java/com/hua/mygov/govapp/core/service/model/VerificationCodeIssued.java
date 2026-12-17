package com.hua.mygov.govapp.core.service.model;

/**
 * Event: εκδόθηκε νέος κωδικός επαλήθευσης για τον χρήστη (εγγραφή ή επαναποστολή, UC-01).
 * Δημοσιεύεται ΜΕΣΑ στη συναλλαγή που αποθηκεύει τον κωδικό· ο listener τρέχει μόνο αν γίνει commit.
 * Ο κωδικός ταξιδεύει μόνο στη μνήμη· στη βάση υπάρχει μόνο το hash του (NFR-03).
 */
public record VerificationCodeIssued(Long userId, String email, int code) {

    @Override
    public String toString() {
        // ο κωδικός δεν γράφεται ποτέ σε log
        return "VerificationCodeIssued[userId=" + userId + "]";
    }
}
