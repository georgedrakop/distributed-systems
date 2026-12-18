package com.hua.mygov.govapp.core.service.features.request;

import com.hua.mygov.govapp.core.model.entity.*;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.model.enums.CommentVisibility;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.repository.*;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.features.common.ActorLoader;
import com.hua.mygov.govapp.core.service.features.common.helpers.Texts;
import com.hua.mygov.govapp.core.service.features.request.helpers.ApplicationDocuments;
import com.hua.mygov.govapp.core.service.features.request.helpers.ApplicationRules;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ApplicationFilter;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.Decision;
import com.hua.mygov.govapp.core.service.model.ServiceResults.StaffApplicationView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.*;

/**
 * Αιτήματα πολίτη, πλευρά υπαλλήλου: UC-08 έως UC-11 (αναζήτηση, λεπτομέρειες, ανάθεση, σχόλια, απόφαση).
 * <p>
 * Συναλλαγές (Πίνακας 12):
 * <ul>
 *   <li>TX-2 απόφαση: SELECT ... FOR UPDATE, UPDATE status, INSERT status_history.</li>
 * </ul>
 */
@Service
public class StaffRequestService {

    static final int MAX_TEXT = 2000;

    private final ApplicationRepository applicationRepository;
    private final DocumentRepository documentRepository;
    private final CommentRepository commentRepository;
    private final StatusHistoryRepository historyRepository;
    private final UserRepository userRepository;
    private final ActorLoader actors;
    private final StatusHistoryRecorder historyRecorder;
    private final Clock clock;

    public StaffRequestService(ApplicationRepository applicationRepository,
                               DocumentRepository documentRepository,
                               CommentRepository commentRepository,
                               StatusHistoryRepository historyRepository,
                               UserRepository userRepository,
                               ActorLoader actors,
                               StatusHistoryRecorder historyRecorder,
                               Clock clock) {
        this.applicationRepository = applicationRepository;
        this.documentRepository = documentRepository;
        this.commentRepository = commentRepository;
        this.historyRepository = historyRepository;
        this.userRepository = userRepository;
        this.actors = actors;
        this.historyRecorder = historyRecorder;
        this.clock = clock;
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
        actors.requireSameDepartment(employee, ApplicationRules.departmentOf(app), "Το αίτημα");
        List<Document> documents = documentRepository.findByApplicationIdOrderByUploadDateAsc(app.getId());
        return new StaffApplicationView(
                app,
                documents,
                ApplicationDocuments.currentDocuments(documents),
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
        actors.requireSameDepartment(employee, ApplicationRules.departmentOf(app), "Το αίτημα");
        if (app.getStatus() != Applicationstatus.PENDING) {
            throw new ConflictException("Το αίτημα έχει ήδη ολοκληρωθεί.");
        }
        Long targetId = assigneeId == null ? employee.getId() : assigneeId;
        User assignee = userRepository.findById(targetId)
                .orElseThrow(() -> new NotFoundException("Ο υπάλληλος δεν βρέθηκε."));
        if (assignee.getRole() != Role.EMPLOYEE || assignee.getDepartment() == null
                || !assignee.getDepartment().getId().equals(ApplicationRules.departmentOf(app))) {
            throw new ConflictException("Ανάθεση επιτρέπεται μόνο σε υπάλληλο του αρμόδιου τμήματος.");
        }
        if (app.getAssignedEmployee() != null && app.getAssignedEmployee().getId().equals(targetId)) {
            throw new ConflictException("Το αίτημα είναι ήδη ανατεθειμένο σε αυτόν τον υπάλληλο.");
        }
        app.setAssignedEmployee(assignee);
        applicationRepository.save(app);
        historyRecorder.recordHistory(app, Applicationstatus.PENDING, Applicationstatus.PENDING, employee,
                "Ανάθεση σε " + assignee.getUsername(), clock.instant());
        return app;
    }

    /** UC-10 σχόλια. PUBLIC τα βλέπει ο πολίτης, INTERNAL μόνο οι υπάλληλοι. */
    @Transactional
    public Comment addComment(Long employeeId, Long applicationId, String text, CommentVisibility visibility) {
        User employee = actors.requireEmployee(employeeId);
        Application app = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new NotFoundException("Το αίτημα δεν βρέθηκε."));
        actors.requireSameDepartment(employee, ApplicationRules.departmentOf(app), "Το αίτημα");
        String body = Texts.trimToNull(text);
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
        actors.requireSameDepartment(employee, ApplicationRules.departmentOf(app), "Το αίτημα");

        String justification = Texts.trimToNull(reason);
        if (decision == Decision.REJECT && justification == null) {
            throw new BusinessRuleException("Η απόρριψη απαιτεί αιτιολογία."); // BR-05
        }
        if (justification != null && justification.length() > MAX_TEXT) {
            throw new BusinessRuleException("Η αιτιολογία υπερβαίνει τους " + MAX_TEXT + " χαρακτήρες.");
        }

        Applicationstatus target = decision == Decision.APPROVE ? Applicationstatus.APPROVED : Applicationstatus.REJECTED;
        Applicationstatus current = app.getStatus();
        if (!ApplicationRules.isAllowedTransition(current, target)) {
            throw new ConflictException("Μη επιτρεπτή μετάβαση από " + current + " σε " + target + "."); // BR-02
        }

        Instant now = clock.instant();
        app.setStatus(target);
        app.setDecidedAt(now);
        app.setDecisionReason(justification);
        applicationRepository.save(app);
        historyRecorder.recordHistory(app, current, target, employee,
                justification != null ? justification : "Έγκριση αιτήματος", now);
        return app;
    }
}
