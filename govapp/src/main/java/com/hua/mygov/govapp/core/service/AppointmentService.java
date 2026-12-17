package com.hua.mygov.govapp.core.service;

import com.hua.mygov.govapp.core.model.entity.*;
import com.hua.mygov.govapp.core.model.enums.Appointmentstatus;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.repository.ApplicationRepository;
import com.hua.mygov.govapp.core.model.repository.AppointmentRepository;
import com.hua.mygov.govapp.core.model.repository.DepartmentRepository;
import com.hua.mygov.govapp.core.model.repository.ServiceScheduleRepository;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.BookAppointmentCommand;
import com.hua.mygov.govapp.core.service.model.ServiceResults.Slot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * UC-07 κράτηση/ακύρωση από πολίτη και UC-12 διαχείριση από υπάλληλο (κύκλος ζωής Σχήμα 16).
 * <p>
 * BR-04 (μη επικαλυπτόμενα ραντεβού ανά τμήμα): ο έλεγχος στον κώδικα ({@code existsOverlapping}) είναι
 * μόνο γρήγορη απόρριψη. Δύο ταυτόχρονες συναλλαγές μπορούν να τον περάσουν και οι δύο· την τελική εγγύηση
 * δίνει το exclusion constraint {@value Appointment#NO_OVERLAP_CONSTRAINT} της βάσης (SQLSTATE 23P01),
 * που εδώ μεταφράζεται σε 409 (T13, Σχήμα 14).
 */
@Service
public class AppointmentService {

    private static final Logger log = LoggerFactory.getLogger(AppointmentService.class);

    private final AppointmentRepository appointmentRepository;
    private final ServiceScheduleRepository scheduleRepository;
    private final DepartmentRepository departmentRepository;
    private final ApplicationRepository applicationRepository;
    private final ActorLoader actors;
    private final TransactionTemplate tx;
    private final Clock clock;

    public AppointmentService(AppointmentRepository appointmentRepository,
                              ServiceScheduleRepository scheduleRepository,
                              DepartmentRepository departmentRepository,
                              ApplicationRepository applicationRepository,
                              ActorLoader actors,
                              PlatformTransactionManager transactionManager,
                              Clock clock) {
        this.appointmentRepository = appointmentRepository;
        this.scheduleRepository = scheduleRepository;
        this.departmentRepository = departmentRepository;
        this.applicationRepository = applicationRepository;
        this.actors = actors;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    // ------------------------------------------------------------------ Πολίτης

    /** UC-07 βήμα 1: ελεύθερα, μελλοντικά slots εντός ωραρίου. */
    @Transactional(readOnly = true)
    public List<Slot> availableSlots(Long departmentId, LocalDate date) {
        if (departmentId == null || date == null) {
            throw new BusinessRuleException("Επιλέξτε υπηρεσία και ημερομηνία.");
        }
        if (!departmentRepository.existsById(departmentId)) {
            throw new NotFoundException("Το τμήμα δεν βρέθηκε.");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (date.isBefore(now.toLocalDate())) {
            return List.of();
        }
        List<Appointment> booked = appointmentRepository
                .findByDepartmentIdAndDateAndStatus(departmentId, date, Appointmentstatus.SCHEDULED);

        List<Slot> slots = new ArrayList<>();
        for (ServiceSchedule w : scheduleRepository.findByDepartmentIdAndDayOfWeekOrderByOpenTimeAsc(departmentId, date.getDayOfWeek())) {
            int open = minutes(w.getOpenTime());
            int close = minutes(w.getCloseTime());
            for (int m = open; m + w.getSlotMinutes() <= close; m += w.getSlotMinutes()) {
                LocalTime start = LocalTime.ofSecondOfDay(m * 60L);
                LocalTime end = LocalTime.ofSecondOfDay((m + w.getSlotMinutes()) * 60L % 86_400);
                boolean future = LocalDateTime.of(date, start).isAfter(now);
                boolean free = booked.stream().noneMatch(a -> overlaps(a, start, end));
                if (future && free) {
                    slots.add(new Slot(date, start, end));
                }
            }
        }
        return slots;
    }

    /**
     * UC-07 / TX-3. Παρελθόν ή εκτός ωραρίου -> 400 (T12). Ταυτόχρονη κράτηση -> μία επιτυχία, μία 409 (T13).
     * Δεν είναι @Transactional: πιάνουμε το σφάλμα του constraint ΕΞΩ από τη συναλλαγή που απέτυχε.
     */
    public Appointment book(Long citizenId, BookAppointmentCommand cmd) {
        User citizen = actors.requireRole(citizenId, Role.CITIZEN);
        if (cmd == null || cmd.departmentId() == null || cmd.date() == null || cmd.startTime() == null) {
            throw new BusinessRuleException("Επιλέξτε υπηρεσία, ημερομηνία και ώρα.");
        }
        Department department = departmentRepository.findById(cmd.departmentId())
                .orElseThrow(() -> new NotFoundException("Το τμήμα δεν βρέθηκε."));

        LocalDateTime start = LocalDateTime.of(cmd.date(), cmd.startTime());
        if (!start.isAfter(LocalDateTime.now(clock))) {
            throw new BusinessRuleException("Δεν μπορείτε να κλείσετε ραντεβού στο παρελθόν.");
        }
        ServiceSchedule window = findWindow(department.getId(), cmd.date(), cmd.startTime())
                .orElseThrow(() -> new BusinessRuleException("Η ώρα δεν αντιστοιχεί σε διαθέσιμο slot εντός ωραρίου."));
        LocalTime end = cmd.startTime().plusMinutes(window.getSlotMinutes());

        Application linked = null;
        if (cmd.applicationId() != null) {
            linked = applicationRepository.findByIdAndUserId(cmd.applicationId(), citizenId)
                    .orElseThrow(() -> new NotFoundException("Το αίτημα δεν βρέθηκε."));
            if (!linked.getApplicationtype().getDepartment().getId().equals(department.getId())) {
                throw new BusinessRuleException("Το αίτημα αφορά άλλη υπηρεσία.");
            }
        }

        // Γρήγορη απόρριψη (όχι εγγύηση)
        if (appointmentRepository.existsOverlapping(department.getId(), cmd.date(), cmd.startTime(), end)) {
            throw new ConflictException("Το slot δεν είναι πλέον διαθέσιμο.");
        }

        final Application link = linked;
        try {
            return tx.execute(status -> {
                Appointment a = new Appointment();
                a.setUser(citizen);
                a.setDepartment(department);
                a.setApplication(link);
                a.setDate(cmd.date());
                a.setStartTime(cmd.startTime());
                a.setEndTime(end);
                a.setStatus(Appointmentstatus.SCHEDULED);
                return appointmentRepository.saveAndFlush(a); // το exclusion constraint ελέγχεται εδώ
            });
        } catch (DataAccessException e) {
            if (DbErrors.violates(e, Appointment.NO_OVERLAP_CONSTRAINT)
                    || DbErrors.hasSqlState(e, DbErrors.EXCLUSION_VIOLATION)) {
                log.info("Σύγκρουση κράτησης τμήμα {} {} {}", department.getId(), cmd.date(), cmd.startTime());
                throw new ConflictException("Το slot δεν είναι πλέον διαθέσιμο.", e);
            }
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public List<Appointment> getMyAppointments(Long citizenId) {
        actors.requireRole(citizenId, Role.CITIZEN);
        return appointmentRepository.findByUserIdOrderByDateDescStartTimeDesc(citizenId);
    }

    /**
     * UC-07 ακύρωση από πολίτη. Ξένο -> 404 (T14). Μόνο μελλοντικό SCHEDULED.
     * SELECT ... FOR UPDATE όπως στις ενέργειες του υπαλλήλου, ώστε ταυτόχρονη ακύρωση από πολίτη και
     * υπάλληλο να σειριοποιείται: ο δεύτερος βλέπει CANCELLED και παίρνει 409 αντί να σβήσει τα στοιχεία του πρώτου.
     */
    @Transactional
    public Appointment cancelByCitizen(Long citizenId, Long appointmentId) {
        actors.requireRole(citizenId, Role.CITIZEN);
        Appointment a = appointmentRepository.findByIdForUpdate(appointmentId)
                .filter(x -> x.getUser() != null && citizenId.equals(x.getUser().getId()))
                .orElseThrow(() -> new NotFoundException("Το ραντεβού δεν βρέθηκε."));
        requireScheduled(a);
        if (!startOf(a).isAfter(LocalDateTime.now(clock))) {
            throw new BusinessRuleException("Δεν μπορείτε να ακυρώσετε ραντεβού που έχει ήδη ξεκινήσει.");
        }
        a.setStatus(Appointmentstatus.CANCELLED); // αποδεσμεύει το slot (μερικό constraint WHERE status='SCHEDULED')
        a.setCancelReason("Ακύρωση από τον πολίτη");
        return appointmentRepository.save(a);
    }

    // ------------------------------------------------------------------ Υπάλληλος (UC-12)

    @Transactional(readOnly = true)
    public List<Appointment> listForDepartment(Long employeeId, LocalDate date) {
        User employee = actors.requireEmployee(employeeId);
        Long dep = employee.getDepartment().getId();
        return date == null
                ? appointmentRepository.findByDepartmentIdOrderByDateAscStartTimeAsc(dep)
                : appointmentRepository.findByDepartmentIdAndDate(dep, date);
    }

    @Transactional
    public Appointment complete(Long employeeId, Long appointmentId) {
        Appointment a = lockedForStaff(employeeId, appointmentId);
        requireScheduled(a);
        requireStarted(a);
        a.setStatus(Appointmentstatus.COMPLETED);
        return appointmentRepository.save(a);
    }

    @Transactional
    public Appointment markNoShow(Long employeeId, Long appointmentId) {
        Appointment a = lockedForStaff(employeeId, appointmentId);
        requireScheduled(a);
        requireStarted(a);
        a.setStatus(Appointmentstatus.NO_SHOW);
        return appointmentRepository.save(a);
    }

    /** Ακύρωση από υπάλληλο: απαιτεί αιτιολογία (BR-05) -> 400. */
    @Transactional
    public Appointment cancelByEmployee(Long employeeId, Long appointmentId, String reason) {
        String justification = reason == null ? null : reason.trim();
        if (justification == null || justification.isEmpty()) {
            throw new BusinessRuleException("Η ακύρωση από υπάλληλο απαιτεί αιτιολογία.");
        }
        Appointment a = lockedForStaff(employeeId, appointmentId);
        requireScheduled(a);
        a.setStatus(Appointmentstatus.CANCELLED);
        a.setCancelReason(justification);
        return appointmentRepository.save(a);
    }

    // ------------------------------------------------------------------ βοηθητικά

    private Appointment lockedForStaff(Long employeeId, Long appointmentId) {
        User employee = actors.requireEmployee(employeeId);
        Appointment a = appointmentRepository.findByIdForUpdate(appointmentId)
                .orElseThrow(() -> new NotFoundException("Το ραντεβού δεν βρέθηκε."));
        actors.requireSameDepartment(employee, a.getDepartment().getId(), "Το ραντεβού");
        return a;
    }

    /** Το slot πρέπει να ξεκινά σε όριο slot μέσα σε κάποιο διάστημα του ωραρίου της ημέρας. */
    private Optional<ServiceSchedule> findWindow(Long departmentId, LocalDate date, LocalTime start) {
        int s = minutes(start);
        if (start.getSecond() != 0 || start.getNano() != 0) {
            return Optional.empty();
        }
        return scheduleRepository.findByDepartmentIdAndDayOfWeekOrderByOpenTimeAsc(departmentId, date.getDayOfWeek())
                .stream()
                .filter(w -> {
                    int open = minutes(w.getOpenTime());
                    int close = minutes(w.getCloseTime());
                    return s >= open
                            && s + w.getSlotMinutes() <= close
                            && (s - open) % w.getSlotMinutes() == 0;
                })
                .findFirst();
    }

    private static void requireScheduled(Appointment a) {
        if (a.getStatus() != Appointmentstatus.SCHEDULED) {
            throw new ConflictException("Το ραντεβού δεν είναι πλέον ενεργό.");
        }
    }

    private void requireStarted(Appointment a) {
        if (startOf(a).isAfter(LocalDateTime.now(clock))) {
            throw new BusinessRuleException("Το ραντεβού δεν έχει ξεκινήσει ακόμη.");
        }
    }

    private static LocalDateTime startOf(Appointment a) {
        return LocalDateTime.of(a.getDate(), a.getStartTime());
    }

    private static boolean overlaps(Appointment a, LocalTime start, LocalTime end) {
        return a.getStartTime().isBefore(end) && a.getEndTime().isAfter(start);
    }

    private static int minutes(LocalTime t) {
        return t.getHour() * 60 + t.getMinute();
    }
}
