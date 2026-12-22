package com.hua.mygov.govapp.core.service.features.request;

import com.hua.mygov.govapp.core.model.entity.*;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.model.enums.CommentVisibility;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.repository.*;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.features.common.ActorLoader;
import com.hua.mygov.govapp.core.service.features.common.FileStorageService;
import com.hua.mygov.govapp.core.service.features.request.helpers.ApplicationDocuments;
import com.hua.mygov.govapp.core.service.features.request.helpers.ApplicationRules;
import com.hua.mygov.govapp.core.service.model.ServiceResults.CitizenApplicationView;
import com.hua.mygov.govapp.core.service.model.ServiceResults.DocumentFile;
import com.hua.mygov.govapp.core.events.BusinessEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Αιτήματα πολίτη, πλευρά ανάγνωσης: UC-06 παρακολούθηση, λήψη δικαιολογητικών, και UC-17 εκπρόθεσμα.
 * <p>
 * Η υποβολή και οι συμπληρώσεις (TX-1, TX-5) είναι στο {@link RequestSubmissionService}, η επεξεργασία από
 * υπάλληλο (TX-2) στο {@link StaffRequestService}.
 */
@Service
public class RequestService {

    private final ApplicationRepository applicationRepository;
    private final DocumentRepository documentRepository;
    private final CommentRepository commentRepository;
    private final StatusHistoryRepository historyRepository;
    private final ActorLoader actors;
    private final FileStorageService fileStorage;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    public RequestService(ApplicationRepository applicationRepository,
                          DocumentRepository documentRepository,
                          CommentRepository commentRepository,
                          StatusHistoryRepository historyRepository,
                          ActorLoader actors,
                          FileStorageService fileStorage,
                          Clock clock,
                          ApplicationEventPublisher events) {
        this.applicationRepository = applicationRepository;
        this.documentRepository = documentRepository;
        this.commentRepository = commentRepository;
        this.historyRepository = historyRepository;
        this.actors = actors;
        this.fileStorage = fileStorage;
        this.clock = clock;
        this.events = events;
    }

    // ================================================================== Πολίτης

    /** UC-06 */
    @Transactional(readOnly = true)
    public List<Application> getMyApplications(Long citizenId) {
        actors.requireRole(citizenId, Role.CITIZEN);
        return applicationRepository.findByUserIdOrderBySubmittedAtDesc(citizenId);
    }

    /** UC-06. Ξένο αίτημα -> 404 (BR-03, T11). Μόνο δημόσια σχόλια (T18). */
    @Transactional(readOnly = true)
    public CitizenApplicationView getMyApplication(Long citizenId, Long applicationId) {
        actors.requireRole(citizenId, Role.CITIZEN);
        Application app = applicationRepository.findByIdAndUserId(applicationId, citizenId)
                .orElseThrow(() -> new NotFoundException("Το αίτημα δεν βρέθηκε."));
        List<Document> documents = documentRepository.findByApplicationIdOrderByUploadDateAsc(app.getId());
        return new CitizenApplicationView(
                app,
                documents,
                ApplicationDocuments.currentDocuments(documents),
                commentRepository.findByApplicationIdAndVisibilityOrderByCreatedAtAsc(app.getId(), CommentVisibility.PUBLIC),
                historyRepository.findByApplicationIdOrderByChangedAtAsc(app.getId()));
    }

    /**
     * Λήψη δικαιολογητικού: πολίτης μόνο δικό του (αλλιώς 404), υπάλληλος μόνο του τμήματός του (403),
     * admin όλα.
     */
    @Transactional(readOnly = true)
    public DocumentFile getDocumentFile(Long actorId, Long documentId) {
        User actor = actors.require(actorId);
        Document doc = documentRepository.findById(documentId)
                .orElseThrow(() -> new NotFoundException("Το έγγραφο δεν βρέθηκε."));
        Application app = doc.getApplication();
        switch (actor.getRole()) {
            case CITIZEN -> {
                if (!app.getUser().getId().equals(actor.getId())) {
                    throw new NotFoundException("Το έγγραφο δεν βρέθηκε.");
                }
            }
            case EMPLOYEE -> {
                User employee = actors.requireEmployee(actorId);
                actors.requireSameDepartment(employee, ApplicationRules.departmentOf(app), "Το έγγραφο");
            }
            case ADMIN -> {
                // ανάγνωση όλων (Πίνακας 2)
            }
        }
        return new DocumentFile(doc, fileStorage.resolveExisting(doc.getFilePath()));
    }

    // ================================================================== Σύστημα (UC-17)

    /**
     * BR-06: σημειώνει ως εκπρόθεσμα τα PENDING που ξεπέρασαν την προθεσμία του τύπου τους.
     * Τα ολοκληρωμένα δεν επηρεάζονται (T21). Καλείται από τον OverdueScheduler.
     *
     * @return πόσα σημειώθηκαν
     */
    @Transactional
    public int markOverdueApplications() {
        Instant now = clock.instant();
        List<Application> expired = applicationRepository.findByStatusAndOverdueFalse(Applicationstatus.PENDING).stream()
                .filter(app -> now.isAfter(app.getSubmittedAt()
                        .plus(Duration.ofDays(app.getApplicationtype().getDeadlineDays()))))
                .toList();
        // Bulk UPDATE μόνο της στήλης overdue, με επανέλεγχο status = PENDING μέσα στη βάση (όχι dirty checking)
        int marked = expired.isEmpty() ? 0
                : applicationRepository.markOverdue(expired.stream().map(Application::getId).toList());
        if (marked > 0) {
            // Ένα γεγονός ανά αίτημα. Αν κάποιο αποφασίστηκε στο μεταξύ (δεν σημειώθηκε), ο consumer
            // αγνοεί το γεγονός του, γιατί σημειώνει εκπρόθεσμα μόνο όσα βλέπει ακόμα PENDING.
            expired.forEach(app -> events.publishEvent(BusinessEvent.applicationOverdue(app, now)));
        }
        return marked;
    }
}
