package com.hua.mygov.govapp.core.model.enums;

/**
 * Κατάσταση λογαριασμού (ERD: USERS.status).
 * PENDING: δημιουργήθηκε αλλά δεν έχει επαληθευτεί το email (UC-01).
 * ACTIVE: μπορεί να συνδεθεί (UC-02).
 */
public enum UserStatus {
    PENDING,
    ACTIVE
}
