package com.hua.mygov.govapp.core.service.features.request;

import com.hua.mygov.govapp.core.model.entity.*;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.features.catalog.CatalogService;
import com.hua.mygov.govapp.core.service.features.common.FileStorageService;
import com.hua.mygov.govapp.core.service.features.common.helpers.Texts;
import com.hua.mygov.govapp.core.service.model.FileUpload;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Έλεγχος δικαιολογητικών αιτήματος (τύπος και μέγεθος αρχείου, κάλυψη των δικαιολογητικών του τύπου) και ο κανόνας
 * «ισχύει το νεότερο» (κύκλος ζωής, Σχήμα 3). Κοινό για την υποβολή, τη συμπλήρωση και τις προβολές.
 * Δεν γράφει τίποτα: καλείται ΠΡΙΝ από κάθε εγγραφή (400, καμία αποθήκευση: T07).
 */
@Component
public class RequestDocumentValidator {

    static final int MAX_FILES = 20;

    private final CatalogService catalogService;
    private final FileStorageService fileStorage;

    public RequestDocumentValidator(CatalogService catalogService, FileStorageService fileStorage) {
        this.catalogService = catalogService;
        this.fileStorage = fileStorage;
    }

    public void validateDocuments(ApplicationType type, List<FileUpload> files) {
        validateDocuments(type, files, true);
    }

    /**
     * Έλεγχος αρχείων (τύπος, μέγεθος) και κάλυψης των δικαιολογητικών του τύπου.
     *
     * @param checkMandatory true στην υποβολή (πρέπει να υπάρχουν όλα τα υποχρεωτικά), false σε συμπλήρωση
     */
    public void validateDocuments(ApplicationType type, List<FileUpload> files, boolean checkMandatory) {
        if (files.size() > MAX_FILES) {
            throw new BusinessRuleException("Επιτρέπονται έως " + MAX_FILES + " αρχεία.");
        }
        List<DocumentRequirement> requirements = catalogService.getRequirements(type.getId());
        Set<String> known = requirements.stream().map(DocumentRequirement::getName).collect(Collectors.toSet());

        Set<String> provided = new HashSet<>();
        for (FileUpload f : files) {
            fileStorage.validate(f, FileStorageService.DOCUMENT_TYPES);
            String docType = Texts.trimToNull(f.documentType());
            if (docType == null) {
                throw new BusinessRuleException("Δηλώστε σε ποιο δικαιολογητικό αντιστοιχεί κάθε αρχείο.");
            }
            if (!known.isEmpty() && !known.contains(docType)) {
                throw new BusinessRuleException("Άγνωστο δικαιολογητικό για τον τύπο αιτήματος: " + docType);
            }
            provided.add(docType);
        }
        if (checkMandatory) {
            List<String> missing = requirements.stream()
                    .filter(DocumentRequirement::isMandatory)
                    .map(DocumentRequirement::getName)
                    .filter(name -> !provided.contains(name))
                    .toList();
            if (!missing.isEmpty()) {
                throw new BusinessRuleException("Λείπουν υποχρεωτικά δικαιολογητικά: " + String.join(", ", missing));
            }
        }
    }

}
