package com.hua.mygov.govapp.core.service.features.request;

import com.hua.mygov.govapp.core.model.entity.*;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.repository.*;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.features.catalog.CatalogService;
import com.hua.mygov.govapp.core.service.features.common.ActorLoader;
import com.hua.mygov.govapp.core.service.features.common.FileStorageService.StoredFile;
import com.hua.mygov.govapp.core.service.features.common.FileStorageService;
import com.hua.mygov.govapp.core.service.features.common.helpers.DbErrors;
import com.hua.mygov.govapp.core.service.features.common.helpers.Texts;
import com.hua.mygov.govapp.core.service.features.request.helpers.ApplicationDocuments;
import com.hua.mygov.govapp.core.service.features.request.helpers.PayloadHashes;
import com.hua.mygov.govapp.core.service.model.FileUpload;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.SubmitApplicationCommand;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Αιτήματα πολίτη, πλευρά εγγραφής: UC-04 υποβολή και UC-06 συμπληρώσεις.
 * <p>
 * Συναλλαγές (Πίνακας 12):
 * <ul>
 *   <li>TX-1 υποβολή: INSERT application + documents + status_history. Η εγγραφή των προσωρινών αρχείων
 *       γίνεται ΠΡΙΝ. Σε UNIQUE violation του πρωτοκόλλου: νέα συναλλαγή με νέο αριθμό.</li>
 *   <li>TX-5 συμπλήρωση: INSERT document + INSERT status_history.</li>
 * </ul>
 * Η επεξεργασία από υπάλληλο (TX-2) είναι στο {@link StaffRequestService} και οι αναγνώσεις στο {@link RequestService}.
 */
@Service
public class RequestSubmissionService {

    private static final Logger log = LoggerFactory.getLogger(RequestSubmissionService.class);

    static final int MAX_PROTOCOL_ATTEMPTS = 3;
    static final int MAX_TEXT = 2000;

    private final ApplicationRepository applicationRepository;
    private final DocumentRepository documentRepository;
    private final ActorLoader actors;
    private final CatalogService catalogService;
    private final ProtocolNumberGenerator protocolGenerator;
    private final FileStorageService fileStorage;
    private final RequestDocumentValidator documentValidator;
    private final StatusHistoryRecorder historyRecorder;
    private final TransactionTemplate tx;
    private final Clock clock;

    public RequestSubmissionService(ApplicationRepository applicationRepository,
                                    DocumentRepository documentRepository,
                                    ActorLoader actors,
                                    CatalogService catalogService,
                                    ProtocolNumberGenerator protocolGenerator,
                                    FileStorageService fileStorage,
                                    RequestDocumentValidator documentValidator,
                                    StatusHistoryRecorder historyRecorder,
                                    PlatformTransactionManager transactionManager,
                                    Clock clock) {
        this.applicationRepository = applicationRepository;
        this.documentRepository = documentRepository;
        this.actors = actors;
        this.catalogService = catalogService;
        this.protocolGenerator = protocolGenerator;
        this.fileStorage = fileStorage;
        this.documentValidator = documentValidator;
        this.historyRecorder = historyRecorder;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    // ================================================================== Πολίτης

    /**
     * UC-04. Η μέθοδος ΔΕΝ είναι @Transactional: ανοίγει δική της συναλλαγή (TX-1) μόνο αφού περάσουν
     * οι έλεγχοι, και ξανανοίγει νέα αν συγκρουστεί το πρωτόκολλο (στην PostgreSQL μια συναλλαγή που
     * απέτυχε σε constraint δεν μπορεί να συνεχίσει). Δεν καλεί το MITOS: τα δικαιολογητικά του τύπου είναι
     * ήδη στη βάση (ο Admin τα όρισε ή τα εισήγαγε από το MITOS), άρα η υποβολή δεν εξαρτάται από τη
     * διαθεσιμότητά του (T22).
     */
    public Application submit(Long citizenId, SubmitApplicationCommand cmd) {
        User citizen = actors.requireRole(citizenId, Role.CITIZEN);
        if (cmd == null || cmd.applicationTypeId() == null) {
            throw new BusinessRuleException("Επιλέξτε τύπο αιτήματος.");
        }
        ApplicationType type = catalogService.getActiveType(cmd.applicationTypeId());
        String description = Texts.trimToNull(cmd.description());
        if (description != null && description.length() > MAX_TEXT) {
            throw new BusinessRuleException("Η περιγραφή υπερβαίνει τους " + MAX_TEXT + " χαρακτήρες.");
        }
        List<FileUpload> files = cmd.files() == null ? List.of() : cmd.files();

        // A2: idempotency key. Ίδιο key + ίδιο περιεχόμενο -> επιστρέφεται το ίδιο αίτημα (καμία 2η επίδραση).
        String key = Texts.trimToNull(cmd.idempotencyKey());
        if (key != null && key.length() > 100) {
            throw new BusinessRuleException("Μη έγκυρο Idempotency-Key.");
        }
        String payloadHash = key == null ? null : PayloadHashes.hashPayload(type.getId(), description, files);
        if (key != null) {
            Optional<Application> previous = applicationRepository.findByIdempotencyKey(key);
            if (previous.isPresent()) {
                return replay(previous.get(), citizen.getId(), payloadHash);
            }
        }

        // Έλεγχοι εισόδου πριν από κάθε εγγραφή (400, καμία αποθήκευση: T07)
        documentValidator.validateDocuments(type, files);

        List<StoredFile> stored = new ArrayList<>();
        try {
            for (FileUpload f : files) {
                stored.add(fileStorage.storeTemp(f, "applications"));
            }
            Persisted result = persistWithProtocolRetry(citizen, type, description, key, payloadHash, stored);
            if (result.created()) {
                fileStorage.promoteAll(stored);   // μετά το commit
            } else {
                fileStorage.discard(stored);      // ταυτόχρονο διπλότυπο (A2): τα αρχεία δεν χρειάζονται
            }
            return result.application();
        } catch (RuntimeException e) {
            fileStorage.discard(stored);          // rollback -> σβήνουμε τα προσωρινά αρχεία
            throw e;
        }
    }

    private record Persisted(Application application, boolean created) {
    }

    private Persisted persistWithProtocolRetry(User citizen, ApplicationType type, String description,
                                               String key, String payloadHash, List<StoredFile> stored) {
        for (int attempt = 1; attempt <= MAX_PROTOCOL_ATTEMPTS; attempt++) {
            String protocol = protocolGenerator.next();
            try {
                Application app = tx.execute(status ->
                        persistSubmission(citizen, type, description, key, payloadHash, protocol, stored));
                return new Persisted(app, true);
            } catch (DataIntegrityViolationException e) {
                if (key != null && DbErrors.violates(e, Application.UQ_IDEMPOTENCY)) {
                    // Δύο ταυτόχρονα requests με το ίδιο key: το UNIQUE κράτησε μόνο το πρώτο
                    Application previous = applicationRepository.findByIdempotencyKey(key).orElseThrow(() -> e);
                    return new Persisted(replay(previous, citizen.getId(), payloadHash), false);
                }
                if (DbErrors.violates(e, Application.UQ_PROTOCOL) && attempt < MAX_PROTOCOL_ATTEMPTS) {
                    log.warn("Σύγκρουση πρωτοκόλλου {} (προσπάθεια {}/{}), νέα συναλλαγή",
                            protocol, attempt, MAX_PROTOCOL_ATTEMPTS);
                    continue;
                }
                throw e;
            }
        }
        throw new IllegalStateException("unreachable");
    }

    /** Σώμα της TX-1. Οποιαδήποτε εξαίρεση εδώ -> rollback ΟΛΩΝ (αίτημα, δικαιολογητικά, ιστορικό): T08. */
    private Application persistSubmission(User citizen, ApplicationType type, String description, String key,
                                          String payloadHash, String protocol, List<StoredFile> stored) {
        Instant now = clock.instant();
        Application app = new Application();
        app.setUser(citizen);
        app.setApplicationtype(type);
        app.setDescription(description);
        app.setStatus(Applicationstatus.PENDING);
        app.setProtocolnumber(protocol);
        app.setSubmittedAt(now);
        app.setOverdue(false);
        app.setIdempotencyKey(key);
        app.setPayloadHash(payloadHash);
        app = applicationRepository.saveAndFlush(app); // flush: το UNIQUE ελέγχεται ΕΔΩ, μέσα στη συναλλαγή

        LocalDateTime uploadTime = LocalDateTime.now(clock);
        for (StoredFile sf : stored) {
            documentRepository.save(ApplicationDocuments.toDocument(sf, app, citizen, uploadTime));
        }
        historyRecorder.recordHistory(app, null, Applicationstatus.PENDING, citizen, "Υποβολή αιτήματος", now);
        return app;
    }

    private Application replay(Application previous, Long citizenId, String payloadHash) {
        if (!previous.getUser().getId().equals(citizenId) || !Objects.equals(previous.getPayloadHash(), payloadHash)) {
            throw new ConflictException("Το Idempotency-Key έχει ήδη χρησιμοποιηθεί με διαφορετικό περιεχόμενο.");
        }
        log.info("Idempotent replay για αίτημα {}", previous.getProtocolnumber());
        return previous;
    }

    /**
     * UC-06 συμπλήρωση / TX-5: νέο δικαιολογητικό. Το παλιό ΔΕΝ διαγράφεται· ισχύει το νεότερο του ίδιου
     * documentType (κύκλος ζωής, Σχήμα 3).
     */
    public Document addDocument(Long citizenId, Long applicationId, FileUpload file) {
        User citizen = actors.requireRole(citizenId, Role.CITIZEN);
        Application app = applicationRepository.findByIdAndUserId(applicationId, citizenId)
                .orElseThrow(() -> new NotFoundException("Το αίτημα δεν βρέθηκε."));
        if (app.getStatus() != Applicationstatus.PENDING) {
            throw new ConflictException("Δεν επιτρέπονται συμπληρώσεις σε ολοκληρωμένο αίτημα.");
        }
        documentValidator.validateDocuments(app.getApplicationtype(), List.of(file), false);

        StoredFile sf = fileStorage.storeTemp(file, "applications");
        try {
            Document saved = tx.execute(status -> {
                Application locked = applicationRepository.findByIdForUpdate(applicationId)
                        .orElseThrow(() -> new NotFoundException("Το αίτημα δεν βρέθηκε."));
                if (locked.getStatus() != Applicationstatus.PENDING) {
                    throw new ConflictException("Δεν επιτρέπονται συμπληρώσεις σε ολοκληρωμένο αίτημα.");
                }
                Document doc = documentRepository.save(
                        ApplicationDocuments.toDocument(sf, locked, citizen, LocalDateTime.now(clock)));
                historyRecorder.recordHistory(locked, Applicationstatus.PENDING, Applicationstatus.PENDING, citizen,
                        "Νέο δικαιολογητικό: " + sf.documentType(), clock.instant());
                return doc;
            });
            fileStorage.promote(sf);
            return saved;
        } catch (RuntimeException e) {
            fileStorage.discard(List.of(sf));
            throw e;
        }
    }
}
