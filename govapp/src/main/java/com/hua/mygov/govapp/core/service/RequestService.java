package com.hua.mygov.govapp.core.service;

import com.hua.mygov.govapp.core.model.entity.*;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.model.enums.CommentVisibility;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.repository.*;
import com.hua.mygov.govapp.core.service.FileStorageService.StoredFile;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.model.FileUpload;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ApplicationFilter;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.Decision;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.SubmitApplicationCommand;
import com.hua.mygov.govapp.core.service.model.ServiceResults.CitizenApplicationView;
import com.hua.mygov.govapp.core.service.model.ServiceResults.DocumentFile;
import com.hua.mygov.govapp.core.service.model.ServiceResults.StaffApplicationView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Αιτήματα πολίτη: UC-04 υποβολή, UC-06 παρακολούθηση/συμπληρώσεις,
 * UC-08 έως UC-11 επεξεργασία από υπάλληλο, UC-17 εκπρόθεσμα.
 * <p>
 * Συναλλαγές (Πίνακας 12):
 * <ul>
 *   <li>TX-1 υποβολή: INSERT application + documents + status_history. Η εγγραφή των προσωρινών αρχείων
 *       γίνεται ΠΡΙΝ. Σε UNIQUE violation του πρωτοκόλλου: νέα συναλλαγή με νέο αριθμό.</li>
 *   <li>TX-2 απόφαση: SELECT ... FOR UPDATE, UPDATE status, INSERT status_history.</li>
 *   <li>TX-5 συμπλήρωση: INSERT document + INSERT status_history.</li>
 * </ul>
 */
@Service
public class RequestService {

    private static final Logger log = LoggerFactory.getLogger(RequestService.class);

    static final int MAX_PROTOCOL_ATTEMPTS = 3;
    static final int MAX_TEXT = 2000;
    static final int MAX_FILES = 20;

    private final ApplicationRepository applicationRepository;
    private final DocumentRepository documentRepository;
    private final CommentRepository commentRepository;
    private final StatusHistoryRepository historyRepository;
    private final UserRepository userRepository;
    private final ActorLoader actors;
    private final CatalogService catalogService;
    private final ProtocolNumberGenerator protocolGenerator;
    private final FileStorageService fileStorage;
    private final TransactionTemplate tx;
    private final Clock clock;

    public RequestService(ApplicationRepository applicationRepository,
                          DocumentRepository documentRepository,
                          CommentRepository commentRepository,
                          StatusHistoryRepository historyRepository,
                          UserRepository userRepository,
                          ActorLoader actors,
                          CatalogService catalogService,
                          ProtocolNumberGenerator protocolGenerator,
                          FileStorageService fileStorage,
                          PlatformTransactionManager transactionManager,
                          Clock clock) {
        this.applicationRepository = applicationRepository;
        this.documentRepository = documentRepository;
        this.commentRepository = commentRepository;
        this.historyRepository = historyRepository;
        this.userRepository = userRepository;
        this.actors = actors;
        this.catalogService = catalogService;
        this.protocolGenerator = protocolGenerator;
        this.fileStorage = fileStorage;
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
        String description = trimToNull(cmd.description());
        if (description != null && description.length() > MAX_TEXT) {
            throw new BusinessRuleException("Η περιγραφή υπερβαίνει τους " + MAX_TEXT + " χαρακτήρες.");
        }
        List<FileUpload> files = cmd.files() == null ? List.of() : cmd.files();

        // A2: idempotency key. Ίδιο key + ίδιο περιεχόμενο -> επιστρέφεται το ίδιο αίτημα (καμία 2η επίδραση).
        String key = trimToNull(cmd.idempotencyKey());
        if (key != null && key.length() > 100) {
            throw new BusinessRuleException("Μη έγκυρο Idempotency-Key.");
        }
        String payloadHash = key == null ? null : hashPayload(type.getId(), description, files);
        if (key != null) {
            Optional<Application> previous = applicationRepository.findByIdempotencyKey(key);
            if (previous.isPresent()) {
                return replay(previous.get(), citizen.getId(), payloadHash);
            }
        }

        // Έλεγχοι εισόδου πριν από κάθε εγγραφή (400, καμία αποθήκευση: T07)
        validateDocuments(type, files);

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
            documentRepository.save(toDocument(sf, app, citizen, uploadTime));
        }
        recordHistory(app, null, Applicationstatus.PENDING, citizen, "Υποβολή αιτήματος", now);
        return app;
    }

    private Application replay(Application previous, Long citizenId, String payloadHash) {
        if (!previous.getUser().getId().equals(citizenId) || !Objects.equals(previous.getPayloadHash(), payloadHash)) {
            throw new ConflictException("Το Idempotency-Key έχει ήδη χρησιμοποιηθεί με διαφορετικό περιεχόμενο.");
        }
        log.info("Idempotent replay για αίτημα {}", previous.getProtocolnumber());
        return previous;
    }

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
                currentDocuments(documents),
                commentRepository.findByApplicationIdAndVisibilityOrderByCreatedAtAsc(app.getId(), CommentVisibility.PUBLIC),
                historyRepository.findByApplicationIdOrderByChangedAtAsc(app.getId()));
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
        validateDocuments(app.getApplicationtype(), List.of(file), false);

        StoredFile sf = fileStorage.storeTemp(file, "applications");
        try {
            Document saved = tx.execute(status -> {
                Application locked = applicationRepository.findByIdForUpdate(applicationId)
                        .orElseThrow(() -> new NotFoundException("Το αίτημα δεν βρέθηκε."));
                if (locked.getStatus() != Applicationstatus.PENDING) {
                    throw new ConflictException("Δεν επιτρέπονται συμπληρώσεις σε ολοκληρωμένο αίτημα.");
                }
                Document doc = documentRepository.save(toDocument(sf, locked, citizen, LocalDateTime.now(clock)));
                recordHistory(locked, Applicationstatus.PENDING, Applicationstatus.PENDING, citizen,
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
                actors.requireSameDepartment(employee, departmentOf(app), "Το έγγραφο");
            }
            case ADMIN -> {
                // ανάγνωση όλων (Πίνακας 2)
            }
        }
        return new DocumentFile(doc, fileStorage.resolveExisting(doc.getFilePath()));
    }

    // ================================================================== Υπάλληλος

    /** UC-08: αιτήματα του τμήματος με φίλτρα. */
    @Transactional(readOnly = true)
    public List<Application> searchForDepartment(Long employeeId, ApplicationFilter filter) {
        User employee = actors.requireEmployee(employeeId);
        ApplicationFilter f = filter == null ? ApplicationFilter.none() : filter;
        return applicationRepository.searchForDepartment(
                employee.getDepartment().getId(),
                f.applicationTypeId(),
                f.status(),
                f.from(),
                f.to(),
                f.overdue(),
                f.onlyAssignedToMe() ? employee.getId() : null);
    }

    /** UC-08: λεπτομέρειες. Άλλο τμήμα -> 403 (T15). */
    @Transactional(readOnly = true)
    public StaffApplicationView getForStaff(Long employeeId, Long applicationId) {
        User employee = actors.requireEmployee(employeeId);
        Application app = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new NotFoundException("Το αίτημα δεν βρέθηκε."));
        actors.requireSameDepartment(employee, departmentOf(app), "Το αίτημα");
        List<Document> documents = documentRepository.findByApplicationIdOrderByUploadDateAsc(app.getId());
        return new StaffApplicationView(
                app,
                documents,
                currentDocuments(documents),
                commentRepository.findByApplicationIdOrderByCreatedAtAsc(app.getId()),
                historyRepository.findByApplicationIdOrderByChangedAtAsc(app.getId()));
    }

    /**
     * UC-09 ανάθεση. Το αίτημα παραμένει PENDING. assigneeId null = ανάθεση στον εαυτό του.
     * Διπλή ή μη επιτρεπτή ανάθεση -> 409 (T16).
     */
    @Transactional
    public Application assign(Long employeeId, Long applicationId, Long assigneeId) {
        User employee = actors.requireEmployee(employeeId);
        Application app = applicationRepository.findByIdForUpdate(applicationId)
                .orElseThrow(() -> new NotFoundException("Το αίτημα δεν βρέθηκε."));
        actors.requireSameDepartment(employee, departmentOf(app), "Το αίτημα");
        if (app.getStatus() != Applicationstatus.PENDING) {
            throw new ConflictException("Το αίτημα έχει ήδη ολοκληρωθεί.");
        }
        Long targetId = assigneeId == null ? employee.getId() : assigneeId;
        User assignee = userRepository.findById(targetId)
                .orElseThrow(() -> new NotFoundException("Ο υπάλληλος δεν βρέθηκε."));
        if (assignee.getRole() != Role.EMPLOYEE || assignee.getDepartment() == null
                || !assignee.getDepartment().getId().equals(departmentOf(app))) {
            throw new ConflictException("Ανάθεση επιτρέπεται μόνο σε υπάλληλο του αρμόδιου τμήματος.");
        }
        if (app.getAssignedEmployee() != null && app.getAssignedEmployee().getId().equals(targetId)) {
            throw new ConflictException("Το αίτημα είναι ήδη ανατεθειμένο σε αυτόν τον υπάλληλο.");
        }
        app.setAssignedEmployee(assignee);
        applicationRepository.save(app);
        recordHistory(app, Applicationstatus.PENDING, Applicationstatus.PENDING, employee,
                "Ανάθεση σε " + assignee.getUsername(), clock.instant());
        return app;
    }

    /** UC-10 σχόλια. PUBLIC τα βλέπει ο πολίτης, INTERNAL μόνο οι υπάλληλοι. */
    @Transactional
    public Comment addComment(Long employeeId, Long applicationId, String text, CommentVisibility visibility) {
        User employee = actors.requireEmployee(employeeId);
        Application app = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new NotFoundException("Το αίτημα δεν βρέθηκε."));
        actors.requireSameDepartment(employee, departmentOf(app), "Το αίτημα");
        String body = trimToNull(text);
        if (body == null) {
            throw new BusinessRuleException("Το σχόλιο δεν μπορεί να είναι κενό.");
        }
        if (body.length() > MAX_TEXT) {
            throw new BusinessRuleException("Το σχόλιο υπερβαίνει τους " + MAX_TEXT + " χαρακτήρες.");
        }
        Comment comment = new Comment();
        comment.setApplication(app);
        comment.setEmployee(employee);
        comment.setComment(body);
        comment.setVisibility(visibility == null ? CommentVisibility.INTERNAL : visibility);
        comment.setCreatedAt(clock.instant());
        return commentRepository.save(comment);
    }

    /**
     * UC-11 / TX-2. Σειρά ελέγχων όπως στο Σχήμα 15: κλείδωμα γραμμής, 403 άλλο τμήμα,
     * 400 απόρριψη χωρίς αιτιολογία, 409 μη επιτρεπτή μετάβαση. Η αλλαγή κατάστασης και το ιστορικό
     * είναι ατομικά: αν αποτύχει το INSERT του ιστορικού, ακυρώνεται και το UPDATE (T17).
     */
    @Transactional
    public Application decide(Long employeeId, Long applicationId, Decision decision, String reason) {
        User employee = actors.requireEmployee(employeeId);
        if (decision == null) {
            throw new BusinessRuleException("Επιλέξτε έγκριση ή απόρριψη.");
        }
        Application app = applicationRepository.findByIdForUpdate(applicationId)
                .orElseThrow(() -> new NotFoundException("Το αίτημα δεν βρέθηκε."));
        actors.requireSameDepartment(employee, departmentOf(app), "Το αίτημα");

        String justification = trimToNull(reason);
        if (decision == Decision.REJECT && justification == null) {
            throw new BusinessRuleException("Η απόρριψη απαιτεί αιτιολογία."); // BR-05
        }
        if (justification != null && justification.length() > MAX_TEXT) {
            throw new BusinessRuleException("Η αιτιολογία υπερβαίνει τους " + MAX_TEXT + " χαρακτήρες.");
        }

        Applicationstatus target = decision == Decision.APPROVE ? Applicationstatus.APPROVED : Applicationstatus.REJECTED;
        Applicationstatus current = app.getStatus();
        if (!isAllowedTransition(current, target)) {
            throw new ConflictException("Μη επιτρεπτή μετάβαση από " + current + " σε " + target + "."); // BR-02
        }

        Instant now = clock.instant();
        app.setStatus(target);
        app.setDecidedAt(now);
        app.setDecisionReason(justification);
        applicationRepository.save(app);
        recordHistory(app, current, target, employee,
                justification != null ? justification : "Έγκριση αιτήματος", now);
        return app;
    }

    /** BR-02: πίνακας επιτρεπτών μεταβάσεων. Οι τελικές καταστάσεις δεν αλλάζουν. */
    static boolean isAllowedTransition(Applicationstatus from, Applicationstatus to) {
        return from == Applicationstatus.PENDING
                && (to == Applicationstatus.APPROVED || to == Applicationstatus.REJECTED);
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
        List<Long> expired = applicationRepository.findByStatusAndOverdueFalse(Applicationstatus.PENDING).stream()
                .filter(app -> now.isAfter(app.getSubmittedAt()
                        .plus(Duration.ofDays(app.getApplicationtype().getDeadlineDays()))))
                .map(Application::getId)
                .toList();
        // Bulk UPDATE μόνο της στήλης overdue, με επανέλεγχο status = PENDING μέσα στη βάση (όχι dirty checking)
        return expired.isEmpty() ? 0 : applicationRepository.markOverdue(expired);
    }

    // ================================================================== βοηθητικά

    private void validateDocuments(ApplicationType type, List<FileUpload> files) {
        validateDocuments(type, files, true);
    }

    /**
     * Έλεγχος αρχείων (τύπος, μέγεθος) και κάλυψης των δικαιολογητικών του τύπου.
     *
     * @param checkMandatory true στην υποβολή (πρέπει να υπάρχουν όλα τα υποχρεωτικά), false σε συμπλήρωση
     */
    private void validateDocuments(ApplicationType type, List<FileUpload> files, boolean checkMandatory) {
        if (files.size() > MAX_FILES) {
            throw new BusinessRuleException("Επιτρέπονται έως " + MAX_FILES + " αρχεία.");
        }
        List<DocumentRequirement> requirements = catalogService.getRequirements(type.getId());
        Set<String> known = requirements.stream().map(DocumentRequirement::getName).collect(Collectors.toSet());

        Set<String> provided = new HashSet<>();
        for (FileUpload f : files) {
            fileStorage.validate(f, FileStorageService.DOCUMENT_TYPES);
            String docType = trimToNull(f.documentType());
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

    /** «Ισχύει το νεότερο»: για κάθε documentType κρατάμε το πιο πρόσφατο. Η λίστα είναι ταξινομημένη αύξουσα. */
    static List<Document> currentDocuments(List<Document> documentsOldestFirst) {
        Map<String, Document> latest = new LinkedHashMap<>();
        for (Document d : documentsOldestFirst) {
            latest.put(d.getDocumentType(), d);
        }
        return List.copyOf(latest.values());
    }

    private Document toDocument(StoredFile sf, Application app, User uploader, LocalDateTime uploadTime) {
        Document d = new Document();
        d.setApplication(app);
        d.setUser(uploader);
        d.setDocumentName(sf.originalFilename());
        d.setDocumentType(trimToNull(sf.documentType()));
        d.setFilePath(sf.finalRelativePath());
        d.setContentType(sf.contentType());
        d.setSizeBytes(sf.size());
        d.setUploadDate(uploadTime);
        return d;
    }

    private void recordHistory(Application app, Applicationstatus from, Applicationstatus to, User by,
                               String reason, Instant at) {
        StatusHistory h = new StatusHistory();
        h.setApplication(app);
        h.setFromStatus(from);
        h.setToStatus(to);
        h.setChangedBy(by);
        h.setReason(reason);
        h.setChangedAt(at);
        historyRepository.save(h);
    }

    private static Long departmentOf(Application app) {
        return app.getApplicationtype().getDepartment().getId();
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    /** A2: hash του περιεχομένου, ώστε ίδιο key με άλλο payload να απορρίπτεται (T24). */
    static String hashPayload(Long typeId, String description, List<FileUpload> files) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(String.valueOf(typeId).getBytes(StandardCharsets.UTF_8));
            md.update((byte) 0);
            md.update(String.valueOf(description).getBytes(StandardCharsets.UTF_8));
            for (FileUpload f : files) {
                md.update((byte) 0);
                md.update(String.valueOf(f.documentType()).getBytes(StandardCharsets.UTF_8));
                md.update((byte) 0);
                md.update(MessageDigest.getInstance("SHA-256").digest(f.content() == null ? new byte[0] : f.content()));
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
