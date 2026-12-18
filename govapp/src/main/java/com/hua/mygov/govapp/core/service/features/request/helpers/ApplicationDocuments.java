package com.hua.mygov.govapp.core.service.features.request.helpers;

import com.hua.mygov.govapp.core.model.entity.*;
import com.hua.mygov.govapp.core.service.features.common.FileStorageService.StoredFile;
import com.hua.mygov.govapp.core.service.features.common.helpers.Texts;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Δικαιολογητικά αιτήματος: δημιουργία της εγγραφής {@code Document} από το αρχείο που γράφτηκε προσωρινά, και ο
 * κανόνας «ισχύει το νεότερο» ανά documentType (κύκλος ζωής, Σχήμα 3). Καθαρές συναρτήσεις, χωρίς εξαρτήσεις.
 */
public final class ApplicationDocuments {

    private ApplicationDocuments() {
    }

    public static Document toDocument(StoredFile sf, Application app, User uploader, LocalDateTime uploadTime) {
        Document d = new Document();
        d.setApplication(app);
        d.setUser(uploader);
        d.setDocumentName(sf.originalFilename());
        d.setDocumentType(Texts.trimToNull(sf.documentType()));
        d.setFilePath(sf.finalRelativePath());
        d.setContentType(sf.contentType());
        d.setSizeBytes(sf.size());
        d.setUploadDate(uploadTime);
        return d;
    }

    /** «Ισχύει το νεότερο»: για κάθε documentType κρατάμε το πιο πρόσφατο. Η λίστα είναι ταξινομημένη αύξουσα. */
    public static List<Document> currentDocuments(List<Document> documentsOldestFirst) {
        Map<String, Document> latest = new LinkedHashMap<>();
        for (Document d : documentsOldestFirst) {
            latest.put(d.getDocumentType(), d);
        }
        return List.copyOf(latest.values());
    }
}
