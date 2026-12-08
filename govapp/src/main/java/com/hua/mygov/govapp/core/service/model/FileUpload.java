package com.hua.mygov.govapp.core.service.model;

/**
 * Αρχείο που ανεβάζει ο χρήστης. Ο controller μετατρέπει το MultipartFile σε FileUpload,
 * ώστε τα services να μην εξαρτώνται από το web layer.
 *
 * @param size
 * @param documentType το όνομα της απαίτησης δικαιολογητικού (DocumentRequirement.name)· null για φωτογραφία αναφοράς
 */
public record FileUpload(String originalFilename, String contentType, long size, byte[] content, String documentType) {

    public long size() {
        return content == null ? 0 : content.length;
    }
}
