package com.hua.mygov.govapp.core.service.features.admin;

import com.hua.mygov.govapp.core.model.entity.*;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.repository.*;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.features.common.ActorLoader;
import com.hua.mygov.govapp.core.service.features.common.helpers.Texts;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ScheduleEntryCommand;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.format.TextStyle;
import java.util.*;

/**
 * UC-15 ωράρια και διαχείριση τμημάτων. Μόνο για ADMIN (T19, T20), εκτός από τις αναγνώσεις που χρειάζονται
 * οι φόρμες του πολίτη (λίστα τμημάτων).
 */
@Service
public class DepartmentAdminService {

    static final int MIN_SLOT_MINUTES = 5;
    static final int MAX_SLOT_MINUTES = 240;

    private final DepartmentRepository departmentRepository;
    private final ServiceScheduleRepository scheduleRepository;
    private final ActorLoader actors;

    public DepartmentAdminService(DepartmentRepository departmentRepository,
                                  ServiceScheduleRepository scheduleRepository,
                                  ActorLoader actors) {
        this.departmentRepository = departmentRepository;
        this.scheduleRepository = scheduleRepository;
        this.actors = actors;
    }

    // ------------------------------------------------------------------ Τμήματα

    @Transactional
    public Department createDepartment(Long adminId, String name, String description) {
        actors.requireRole(adminId, Role.ADMIN);
        String n = AdminInputs.required(name, "Το όνομα τμήματος");
        if (departmentRepository.existsByName(n)) {
            throw new ConflictException("Υπάρχει ήδη τμήμα με αυτό το όνομα.");
        }
        Department d = new Department();
        d.setName(n);
        d.setDescription(Texts.trimToNull(description));
        try {
            // saveAndFlush: ταυτόχρονη δημιουργία με ίδιο όνομα σκάει εδώ (UNIQUE) και γίνεται 409, όχι 500 στο commit
            return departmentRepository.saveAndFlush(d);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new ConflictException("Υπάρχει ήδη τμήμα με αυτό το όνομα.", e);
        }
    }

    @Transactional(readOnly = true)
    public List<Department> listDepartments() {
        return departmentRepository.findAll();
    }

    // ------------------------------------------------------------------ UC-15 ωράρια

    /**
     * Αντικαθιστά όλο το ωράριο του τμήματος σε μία συναλλαγή. Μη έγκυρο ωράριο -> 400 και τίποτα δεν αλλάζει.
     * Τα ήδη κλεισμένα ραντεβού δεν ακυρώνονται αυτόματα.
     */
    @Transactional
    public List<ServiceSchedule> setSchedule(Long adminId, Long departmentId, List<ScheduleEntryCommand> entries) {
        actors.requireRole(adminId, Role.ADMIN);
        List<ScheduleEntryCommand> list = entries == null ? List.of() : entries;
        validateSchedule(list);
        if (departmentId == null) {
            throw new BusinessRuleException("Επιλέξτε τμήμα.");
        }
        // Lock στο τμήμα πριν από DELETE + INSERT: δύο ταυτόχρονες αποθηκεύσεις ωραρίου γίνονται η μία μετά
        // την άλλη. Χωρίς αυτό, το DELETE της δεύτερης δεν βλέπει τις γραμμές που μόλις έγραψε η πρώτη
        // (READ COMMITTED) και το τμήμα θα κατέληγε με διπλό ωράριο.
        Department department = departmentRepository.lockById(departmentId)
                .orElseThrow(() -> new NotFoundException("Το τμήμα δεν βρέθηκε."));

        scheduleRepository.deleteByDepartmentId(departmentId);
        List<ServiceSchedule> saved = new ArrayList<>();
        for (ScheduleEntryCommand e : list) {
            ServiceSchedule s = new ServiceSchedule();
            s.setDepartment(department);
            s.setDayOfWeek(e.dayOfWeek());
            s.setOpenTime(e.openTime());
            s.setCloseTime(e.closeTime());
            s.setSlotMinutes(e.slotMinutes());
            saved.add(scheduleRepository.save(s));
        }
        return saved;
    }

    /** Για τη σελίδα ωραρίου (UC-15). */
    @Transactional(readOnly = true)
    public Department getDepartment(Long departmentId) {
        if (departmentId == null) {
            throw new NotFoundException("Το τμήμα δεν βρέθηκε.");
        }
        return departmentRepository.findById(departmentId)
                .orElseThrow(() -> new NotFoundException("Το τμήμα δεν βρέθηκε."));
    }

    /** Όνομα ημέρας στα ελληνικά για τα μηνύματα (π.χ. «Δευτέρα» αντί για MONDAY). */
    public static String dayLabel(DayOfWeek day) {
        return day == null ? "" : day.getDisplayName(TextStyle.FULL, Locale.forLanguageTag("el"));
    }

    @Transactional(readOnly = true)
    public List<ServiceSchedule> getSchedule(Long departmentId) {
        return scheduleRepository.findByDepartmentIdOrderByDayOfWeekAscOpenTimeAsc(departmentId);
    }

    static void validateSchedule(List<ScheduleEntryCommand> entries) {
        for (ScheduleEntryCommand e : entries) {
            if (e.dayOfWeek() == null || e.openTime() == null || e.closeTime() == null) {
                throw new BusinessRuleException("Κάθε διάστημα ωραρίου χρειάζεται ημέρα, ώρα έναρξης και λήξης.");
            }
            if (!e.openTime().isBefore(e.closeTime())) {
                throw new BusinessRuleException("Η ώρα έναρξης πρέπει να είναι πριν από τη λήξη (" + dayLabel(e.dayOfWeek()) + ").");
            }
            if (e.slotMinutes() < MIN_SLOT_MINUTES || e.slotMinutes() > MAX_SLOT_MINUTES) {
                throw new BusinessRuleException("Η διάρκεια ραντεβού πρέπει να είναι " + MIN_SLOT_MINUTES + "-"
                        + MAX_SLOT_MINUTES + " λεπτά (" + dayLabel(e.dayOfWeek()) + ").");
            }
            if (Duration.between(e.openTime(), e.closeTime()).toMinutes() < e.slotMinutes()) {
                throw new BusinessRuleException("Το διάστημα " + e.openTime() + "-" + e.closeTime() + " (" + dayLabel(e.dayOfWeek())
                        + ") δεν χωράει ούτε ένα ραντεβού.");
            }
        }
        // Μη επικαλυπτόμενα διαστήματα στην ίδια ημέρα
        for (int i = 0; i < entries.size(); i++) {
            for (int j = i + 1; j < entries.size(); j++) {
                ScheduleEntryCommand a = entries.get(i);
                ScheduleEntryCommand b = entries.get(j);
                if (a.dayOfWeek() == b.dayOfWeek()
                        && a.openTime().isBefore(b.closeTime()) && b.openTime().isBefore(a.closeTime())) {
                    throw new BusinessRuleException("Επικαλυπτόμενα διαστήματα ωραρίου την ημέρα " + dayLabel(a.dayOfWeek()) + ".");
                }
            }
        }
    }
}
