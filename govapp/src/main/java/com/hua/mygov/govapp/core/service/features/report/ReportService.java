package com.hua.mygov.govapp.core.service.features.report;

import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.ProblemReport;
import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.Problemstatus;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.repository.DepartmentRepository;
import com.hua.mygov.govapp.core.model.repository.ProblemReportRepository;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.features.common.ActorLoader;
import com.hua.mygov.govapp.core.service.features.common.FileStorageService.StoredFile;
import com.hua.mygov.govapp.core.service.features.common.FileStorageService;
import com.hua.mygov.govapp.core.service.features.report.helpers.ReportInputs;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ProblemReportCommand;
import com.hua.mygov.govapp.core.service.model.ServiceResults.DocumentFile;
import com.hua.mygov.govapp.core.service.features.admin.live.StatsChanged;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.util.List;

/**
 * UC-05 Αναφορά προβλήματος και ο χειρισμός της από τον υπάλληλο (κύκλος ζωής Σχήμα 17):
 * SUBMITTED -> RESOLVED ή SUBMITTED -> REJECTED (με αιτιολογία, BR-05).
 */
@Service
public class ReportService {

    static final int MAX_TITLE = 200;
    static final int MAX_TEXT = 2000;

    private final ProblemReportRepository reportRepository;
    private final DepartmentRepository departmentRepository;
    private final ActorLoader actors;
    private final FileStorageService fileStorage;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    public ReportService(ProblemReportRepository reportRepository,
                         DepartmentRepository departmentRepository,
                         ActorLoader actors,
                         FileStorageService fileStorage,
                         PlatformTransactionManager transactionManager,
                         Clock clock,
                         ApplicationEventPublisher events) {
        this.reportRepository = reportRepository;
        this.departmentRepository = departmentRepository;
        this.actors = actors;
        this.fileStorage = fileStorage;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.events = events;
    }

    // ------------------------------------------------------------------ Πολίτης

    /** UC-05. Ελλιπή στοιχεία -> 400 (T10). Η φωτογραφία είναι προαιρετική. */
    public ProblemReport submit(Long citizenId, ProblemReportCommand cmd) {
        User citizen = actors.requireRole(citizenId, Role.CITIZEN);
        if (cmd == null || cmd.departmentId() == null) {
            throw new BusinessRuleException("Επιλέξτε κατηγορία / αρμόδια υπηρεσία.");
        }
        String title = ReportInputs.required(cmd.title(), "Ο τίτλος", MAX_TITLE);
        String description = ReportInputs.required(cmd.description(), "Η περιγραφή", MAX_TEXT);
        String location = ReportInputs.required(cmd.location(), "Η διεύθυνση", MAX_TITLE);
        Department department = departmentRepository.findById(cmd.departmentId())
                .orElseThrow(() -> new NotFoundException("Το τμήμα δεν βρέθηκε."));

        StoredFile photo = null;
        if (cmd.photo() != null) {
            fileStorage.validate(cmd.photo(), FileStorageService.IMAGE_TYPES);
            photo = fileStorage.storeTemp(cmd.photo(), "reports");
        }
        final StoredFile storedPhoto = photo;
        try {
            ProblemReport saved = tx.execute(status -> {
                ProblemReport r = new ProblemReport();
                r.setUser(citizen);
                r.setDepartment(department);
                r.setTitle(title);
                r.setDescription(description);
                r.setLocation(location);
                r.setProblemstatus(Problemstatus.SUBMITTED);
                r.setCreatedAt(clock.instant());
                r.setPhotoPath(storedPhoto == null ? null : storedPhoto.finalRelativePath());
                ProblemReport stored = reportRepository.save(r);
                statsChanged(stored);   // μέσα στη συναλλαγή του tx.execute
                return stored;
            });
            if (storedPhoto != null) {
                fileStorage.promote(storedPhoto);
            }
            return saved;
        } catch (RuntimeException e) {
            if (storedPhoto != null) {
                fileStorage.discard(List.of(storedPhoto));
            }
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public List<ProblemReport> getMyReports(Long citizenId) {
        actors.requireRole(citizenId, Role.CITIZEN);
        return reportRepository.findByUserIdOrderByCreatedAtDesc(citizenId);
    }

    /** Ξένη αναφορά -> 404 (BR-03). */
    @Transactional(readOnly = true)
    public ProblemReport getMyReport(Long citizenId, Long reportId) {
        actors.requireRole(citizenId, Role.CITIZEN);
        return reportRepository.findByIdAndUserId(reportId, citizenId)
                .orElseThrow(() -> new NotFoundException("Η αναφορά δεν βρέθηκε."));
    }

    /** Φωτογραφία αναφοράς: πολίτης μόνο δική του (404), υπάλληλος μόνο του τμήματός του (403), admin όλες. */
    @Transactional(readOnly = true)
    public DocumentFile getPhoto(Long actorId, Long reportId) {
        User actor = actors.require(actorId);
        ProblemReport r = reportRepository.findById(reportId)
                .orElseThrow(() -> new NotFoundException("Η αναφορά δεν βρέθηκε."));
        if (actor.getRole() == Role.CITIZEN && !r.getUser().getId().equals(actor.getId())) {
            throw new NotFoundException("Η αναφορά δεν βρέθηκε.");
        }
        if (actor.getRole() == Role.EMPLOYEE) {
            actors.requireSameDepartment(actors.requireEmployee(actorId), r.getDepartment().getId(), "Η αναφορά");
        }
        if (r.getPhotoPath() == null) {
            throw new NotFoundException("Η αναφορά δεν έχει φωτογραφία.");
        }
        return new DocumentFile(null, fileStorage.resolveExisting(r.getPhotoPath()));
    }

    // ------------------------------------------------------------------ Υπάλληλος

    @Transactional(readOnly = true)
    public List<ProblemReport> listForDepartment(Long employeeId, Problemstatus status) {
        User employee = actors.requireEmployee(employeeId);
        Long dep = employee.getDepartment().getId();
        return status == null
                ? reportRepository.findByDepartmentIdOrderByCreatedAtDesc(dep)
                : reportRepository.findByDepartmentIdAndProblemstatus(dep, status);
    }

    @Transactional(readOnly = true)
    public ProblemReport getForStaff(Long employeeId, Long reportId) {
        User employee = actors.requireEmployee(employeeId);
        ProblemReport r = reportRepository.findById(reportId)
                .orElseThrow(() -> new NotFoundException("Η αναφορά δεν βρέθηκε."));
        actors.requireSameDepartment(employee, r.getDepartment().getId(), "Η αναφορά");
        return r;
    }

    /** Ο υπάλληλος αναλαμβάνει τον χειρισμό. Η κατάσταση δεν αλλάζει (Σχήμα 17). */
    @Transactional
    public ProblemReport take(Long employeeId, Long reportId) {
        User employee = actors.requireEmployee(employeeId);
        ProblemReport r = lockedForStaff(employee, reportId);
        requireOpen(r);
        if (r.getEmployee() != null && r.getEmployee().getId().equals(employee.getId())) {
            throw new ConflictException("Έχετε ήδη αναλάβει αυτή την αναφορά.");
        }
        r.setEmployee(employee);
        ProblemReport saved = reportRepository.save(r);
        statsChanged(saved);
        return saved;
    }

    @Transactional
    public ProblemReport resolve(Long employeeId, Long reportId) {
        User employee = actors.requireEmployee(employeeId);
        ProblemReport r = lockedForStaff(employee, reportId);
        requireOpen(r);
        if (r.getEmployee() == null) {
            r.setEmployee(employee);
        }
        r.setProblemstatus(Problemstatus.RESOLVED);
        ProblemReport saved = reportRepository.save(r);
        statsChanged(saved);
        return saved;
    }

    /** Απόρριψη: απαιτεί αιτιολογία (BR-05) -> 400. */
    @Transactional
    public ProblemReport reject(Long employeeId, Long reportId, String reason) {
        User employee = actors.requireEmployee(employeeId);
        String justification = ReportInputs.required(reason, "Η αιτιολογία", MAX_TEXT);
        ProblemReport r = lockedForStaff(employee, reportId);
        requireOpen(r);
        if (r.getEmployee() == null) {
            r.setEmployee(employee);
        }
        r.setProblemstatus(Problemstatus.REJECTED);
        r.setRejectReason(justification);
        ProblemReport saved = reportRepository.save(r);
        statsChanged(saved);
        return saved;
    }

    // ------------------------------------------------------------------ βοηθητικά

    /** Γεγονός για τα στατιστικά: δημοσιεύεται μέσα στην τρέχουσα συναλλαγή. */
    private void statsChanged(ProblemReport r) {
        Long departmentId = r.getDepartment() == null ? null : r.getDepartment().getId();
        events.publishEvent(new StatsChanged(departmentId, "report." + r.getProblemstatus()));
    }

    private ProblemReport lockedForStaff(User employee, Long reportId) {
        ProblemReport r = reportRepository.findByIdForUpdate(reportId)
                .orElseThrow(() -> new NotFoundException("Η αναφορά δεν βρέθηκε."));
        actors.requireSameDepartment(employee, r.getDepartment().getId(), "Η αναφορά");
        return r;
    }

    private static void requireOpen(ProblemReport r) {
        if (r.getProblemstatus() != Problemstatus.SUBMITTED) {
            throw new ConflictException("Η αναφορά έχει ήδη κλείσει.");
        }
    }

}
