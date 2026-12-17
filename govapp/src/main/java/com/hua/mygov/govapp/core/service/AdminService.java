package com.hua.mygov.govapp.core.service;

import com.hua.mygov.govapp.core.model.entity.*;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.model.enums.Problemstatus;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import com.hua.mygov.govapp.core.model.repository.*;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ApplicationTypeCommand;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.RequirementCommand;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ScheduleEntryCommand;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.StaffAccountCommand;
import com.hua.mygov.govapp.core.service.model.ServiceResults.DepartmentStats;
import com.hua.mygov.govapp.core.service.model.ServiceResults.MitosImportResult;
import com.hua.mygov.govapp.integration.dto.ProcedureDTO;
import com.hua.mygov.govapp.core.service.model.ServiceResults.Statistics;
import org.apache.commons.validator.routines.EmailValidator;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.format.TextStyle;
import java.time.Instant;
import java.util.*;

/**
 * UC-13 τύποι αιτημάτων και δικαιολογητικά, UC-14 αντιστοίχιση σε τμήματα, UC-15 ωράρια,
 * UC-16 στατιστικά, και δημιουργία λογαριασμών προσωπικού (ΠΑ-02). Όλα μόνο για ADMIN (T19, T20).
 */
@Service
public class AdminService {

    static final int MIN_SLOT_MINUTES = 5;
    static final int MAX_SLOT_MINUTES = 240;
    /** Μέγιστο μήκος ονόματος δικαιολογητικού (όσο και το πεδίο της φόρμας). */
    static final int MAX_REQUIREMENT_NAME = 120;

    private final ApplicationTypeRepository typeRepository;
    private final DocumentRequirementRepository requirementRepository;
    private final DepartmentRepository departmentRepository;
    private final ServiceScheduleRepository scheduleRepository;
    private final ApplicationRepository applicationRepository;
    private final ProblemReportRepository reportRepository;
    private final UserRepository userRepository;
    private final CatalogService catalogService;
    private final ActorLoader actors;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public AdminService(ApplicationTypeRepository typeRepository,
                        DocumentRequirementRepository requirementRepository,
                        DepartmentRepository departmentRepository,
                        ServiceScheduleRepository scheduleRepository,
                        ApplicationRepository applicationRepository,
                        ProblemReportRepository reportRepository,
                        UserRepository userRepository,
                        CatalogService catalogService,
                        ActorLoader actors,
                        PasswordEncoder passwordEncoder,
                        Clock clock) {
        this.typeRepository = typeRepository;
        this.requirementRepository = requirementRepository;
        this.departmentRepository = departmentRepository;
        this.scheduleRepository = scheduleRepository;
        this.applicationRepository = applicationRepository;
        this.reportRepository = reportRepository;
        this.userRepository = userRepository;
        this.catalogService = catalogService;
        this.actors = actors;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ Τμήματα

    @Transactional
    public Department createDepartment(Long adminId, String name, String description) {
        actors.requireRole(adminId, Role.ADMIN);
        String n = required(name, "Το όνομα τμήματος");
        if (departmentRepository.existsByName(n)) {
            throw new ConflictException("Υπάρχει ήδη τμήμα με αυτό το όνομα.");
        }
        Department d = new Department();
        d.setName(n);
        d.setDescription(trimToNull(description));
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

    // ------------------------------------------------------------------ UC-13 / UC-14 τύποι αιτημάτων

    /**
     * Δημιουργία τύπου. Διπλό όνομα -> 409, ανύπαρκτο τμήμα -> 404. Αν δοθεί κωδικός MITOS, επιβεβαιώνεται
     * με GET πριν αποθηκευτεί (εκτός συναλλαγής, άρα η μέθοδος δεν είναι @Transactional).
     */
    public ApplicationType createApplicationType(Long adminId, ApplicationTypeCommand cmd) {
        actors.requireRole(adminId, Role.ADMIN);
        String name = required(cmd.name(), "Το όνομα τύπου");
        if (typeRepository.existsByName(name)) {
            throw new ConflictException("Υπάρχει ήδη τύπος αιτήματος με αυτό το όνομα.");
        }
        Department department = department(cmd.departmentId());
        String mitosId = checkedMitosId(cmd.mitosId());

        ApplicationType type = new ApplicationType();
        type.setName(name);
        type.setDescription(trimToNull(cmd.description()));
        type.setDepartment(department);
        type.setMitosId(mitosId);
        type.setDeadlineDays(deadline(cmd.deadlineDays(), 30));
        type.setActive(true);
        return saveType(type);
    }

    public ApplicationType updateApplicationType(Long adminId, Long typeId, ApplicationTypeCommand cmd) {
        actors.requireRole(adminId, Role.ADMIN);
        ApplicationType type = type(typeId);
        if (cmd.name() != null) {
            String name = required(cmd.name(), "Το όνομα τύπου");
            if (typeRepository.existsByNameAndIdNot(name, typeId)) {
                throw new ConflictException("Υπάρχει ήδη τύπος αιτήματος με αυτό το όνομα.");
            }
            type.setName(name);
        }
        if (cmd.description() != null) {
            type.setDescription(trimToNull(cmd.description()));
        }
        if (cmd.departmentId() != null) {
            type.setDepartment(department(cmd.departmentId()));
        }
        if (cmd.mitosId() != null && !Objects.equals(trimToNull(cmd.mitosId()), type.getMitosId())) {
            // GET στο MITOS μόνο όταν αλλάζει ο κωδικός· κενό = αφαίρεση
            type.setMitosId(checkedMitosId(cmd.mitosId()));
        }
        if (cmd.deadlineDays() != null) {
            type.setDeadlineDays(deadline(cmd.deadlineDays(), type.getDeadlineDays()));
        }
        return saveType(type);
    }

    /** UC-14: αντιστοίχιση τύπου σε τμήμα. Ανύπαρκτο τμήμα -> 404. */
    @Transactional
    public ApplicationType assignDepartment(Long adminId, Long typeId, Long departmentId) {
        actors.requireRole(adminId, Role.ADMIN);
        ApplicationType type = type(typeId);
        type.setDepartment(department(departmentId));
        return typeRepository.save(type);
    }

    /** UC-13: απενεργοποίηση αντί διαγραφής (τα υπάρχοντα αιτήματα κρατούν τον τύπο τους). */
    @Transactional
    public ApplicationType setActive(Long adminId, Long typeId, boolean active) {
        actors.requireRole(adminId, Role.ADMIN);
        ApplicationType type = type(typeId);
        type.setActive(active);
        return typeRepository.save(type);
    }

    @Transactional(readOnly = true)
    public List<ApplicationType> listAllTypes(Long adminId) {
        actors.requireRole(adminId, Role.ADMIN);
        return typeRepository.findAll();
    }

    /** Τύπος για τη σελίδα επεξεργασίας (UC-13), και ανενεργός. */
    @Transactional(readOnly = true)
    public ApplicationType getType(Long adminId, Long typeId) {
        actors.requireRole(adminId, Role.ADMIN);
        return type(typeId);
    }

    // ------------------------------------------------------------------ UC-13 δικαιολογητικά

    @Transactional(readOnly = true)
    public List<DocumentRequirement> listRequirements(Long adminId, Long typeId) {
        actors.requireRole(adminId, Role.ADMIN);
        type(typeId);
        return requirementRepository.findByApplicationTypeIdOrderByNameAsc(typeId);
    }

    /**
     * Εισαγωγή δικαιολογητικών από το MITOS (UC-13). GET στη διαδικασία του τύπου και μετατροπή κάθε
     * {@code process_evidence} σε {@link DocumentRequirement}, ώστε ο Admin να μην τα πληκτρολογεί.
     * Τα αποτελέσματα είναι πρόταση: ο Admin μετά διορθώνει, σβήνει ή αλλάζει τα υποχρεωτικά.
     * <ul>
     *   <li>Το GET γίνεται εκτός συναλλαγής· οι εγγραφές μπαίνουν όλες μαζί ({@code saveAll}, μία συναλλαγή).</li>
     *   <li>Όσα υπάρχουν ήδη με το ίδιο όνομα παραλείπονται, άρα η επανάληψη είναι ασφαλής.</li>
     *   <li>MITOS εκτός λειτουργίας: {@code RemoteUnavailableException} και καμία αλλαγή.</li>
     * </ul>
     */
    public MitosImportResult importRequirementsFromMitos(Long adminId, Long typeId) {
        actors.requireRole(adminId, Role.ADMIN);
        ApplicationType type = type(typeId);
        if (type.getMitosId() == null || type.getMitosId().isBlank()) {
            throw new BusinessRuleException("Ορίστε πρώτα τον κωδικό MITOS της υπηρεσίας.");
        }
        ProcedureDTO procedure = catalogService.requireProcedure(type);
        String title = procedure.titleEl() != null ? procedure.titleEl() : procedure.titleEn();
        if (procedure.evidences() == null || procedure.evidences().isEmpty()) {
            String summary = procedure.evidencesSummary() != null ? " (" + procedure.evidencesSummary() + ")" : "";
            throw new BusinessRuleException("Το MITOS δεν δίνει δικαιολογητικά για αυτή τη διαδικασία" + summary + ".");
        }

        Set<String> existing = new HashSet<>();
        requirementRepository.findByApplicationTypeIdOrderByNameAsc(typeId)
                .forEach(r -> existing.add(r.getName().toLowerCase(Locale.ROOT)));

        List<DocumentRequirement> toAdd = new ArrayList<>();
        int skipped = 0;
        for (ProcedureDTO.Evidence ev : procedure.evidences()) {
            String text = trimToNull(ev.description()) != null ? trimToNull(ev.description()) : trimToNull(ev.type());
            if (text == null) {
                skipped++;
                continue;
            }
            String name = shorten(text, MAX_REQUIREMENT_NAME);
            if (!existing.add(name.toLowerCase(Locale.ROOT))) {
                skipped++;
                continue;
            }
            DocumentRequirement r = new DocumentRequirement();
            r.setApplicationType(type);
            r.setName(name);
            r.setMandatory(true);
            String instructions = name.equals(text) ? null : text;
            if (trimToNull(ev.type()) != null && !ev.type().trim().equals(text)) {
                instructions = instructions == null ? "Κατηγορία MITOS: " + ev.type().trim()
                        : instructions + " · Κατηγορία MITOS: " + ev.type().trim();
            }
            r.setInstructions(instructions == null ? null : shorten(instructions, 2000));
            toAdd.add(r);
        }
        try {
            requirementRepository.saveAll(toAdd);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new ConflictException("Τα δικαιολογητικά άλλαξαν ταυτόχρονα. Δοκιμάστε ξανά.", e);
        }
        return new MitosImportResult(toAdd.size(), skipped, title);
    }

    /** Κόβει σε όριο λέξης και προσθέτει «…» όταν το κείμενο είναι μεγαλύτερο από {@code max}. */
    static String shorten(String text, int max) {
        String t = text.replaceAll("\\s+", " ").trim();
        if (t.length() <= max) {
            return t;
        }
        int cut = t.lastIndexOf(' ', max - 1);
        if (cut < max / 2) {
            cut = max - 1;
        }
        return t.substring(0, cut).trim() + "…";
    }

    @Transactional
    public DocumentRequirement addRequirement(Long adminId, Long typeId, RequirementCommand cmd) {
        actors.requireRole(adminId, Role.ADMIN);
        ApplicationType type = type(typeId);
        String name = required(cmd.name(), "Το όνομα δικαιολογητικού");
        if (requirementRepository.existsByApplicationTypeIdAndName(typeId, name)) {
            throw new ConflictException("Το δικαιολογητικό υπάρχει ήδη για αυτόν τον τύπο.");
        }
        DocumentRequirement r = new DocumentRequirement();
        r.setApplicationType(type);
        r.setName(name);
        r.setMandatory(cmd.mandatory());
        r.setInstructions(trimToNull(cmd.instructions()));
        return requirementRepository.save(r);
    }

    /**
     * Αφαίρεση δικαιολογητικού. Τα ήδη ανεβασμένα έγγραφα κρατούν το documentType τους, επειδή
     * το Document δεν έχει FK στην απαίτηση.
     */
    @Transactional
    public Long removeRequirement(Long adminId, Long requirementId) {
        actors.requireRole(adminId, Role.ADMIN);
        DocumentRequirement r = requirementRepository.findById(requirementId)
                .orElseThrow(() -> new NotFoundException("Το δικαιολογητικό δεν βρέθηκε."));
        Long typeId = r.getApplicationType().getId();
        requirementRepository.delete(r);
        return typeId; // για να επιστρέψει ο controller στη σελίδα του τύπου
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

    // ------------------------------------------------------------------ ΠΑ-02 λογαριασμοί προσωπικού

    @Transactional
    public User createStaffAccount(Long adminId, StaffAccountCommand cmd) {
        actors.requireRole(adminId, Role.ADMIN);
        if (cmd.role() == null || cmd.role() == Role.CITIZEN) {
            throw new BusinessRuleException("Ο ρόλος πρέπει να είναι EMPLOYEE ή ADMIN.");
        }
        String username = required(cmd.username(), "Το όνομα χρήστη");
        if (username.contains("@")) {
            throw new BusinessRuleException("Το όνομα χρήστη δεν μπορεί να περιέχει '@'.");
        }
        String email = required(cmd.email(), "Το email").toLowerCase(Locale.ROOT);
        if (!EmailValidator.getInstance().isValid(email)) {
            throw new BusinessRuleException("Μη έγκυρη μορφή email.");
        }
        if (cmd.password() == null || cmd.password().length() < AuthService.MIN_PASSWORD_LENGTH) {
            throw new BusinessRuleException("Ο κωδικός πρέπει να έχει τουλάχιστον "
                    + AuthService.MIN_PASSWORD_LENGTH + " χαρακτήρες.");
        }
        if (userRepository.existsByEmail(email) || userRepository.existsByUsername(username)) {
            throw new ConflictException("Το email ή το όνομα χρήστη χρησιμοποιείται ήδη.");
        }
        User u = new User();
        u.setUsername(username);
        u.setEmail(email);
        u.setPassword(passwordEncoder.encode(cmd.password()));
        u.setRole(cmd.role());
        u.setStatus(UserStatus.ACTIVE);
        u.setCreatedAt(clock.instant());
        if (cmd.role() == Role.EMPLOYEE) {
            u.setDepartment(department(cmd.departmentId())); // ΠΑ-01: ο υπάλληλος ανήκει σε ένα τμήμα
        }
        try {
            return userRepository.saveAndFlush(u); // ταυτόχρονη δημιουργία: το UNIQUE κρίνει -> 409
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new ConflictException("Το email ή το όνομα χρήστη χρησιμοποιείται ήδη.", e);
        }
    }

    // ------------------------------------------------------------------ UC-16 στατιστικά

    @Transactional(readOnly = true)
    public Statistics statistics(Long adminId) {
        actors.requireRole(adminId, Role.ADMIN);

        Map<Applicationstatus, Long> byStatus = new EnumMap<>(Applicationstatus.class);
        for (Applicationstatus s : Applicationstatus.values()) {
            byStatus.put(s, 0L);
        }
        for (Object[] row : applicationRepository.countByStatus()) {
            byStatus.put((Applicationstatus) row[0], ((Number) row[1]).longValue());
        }

        Map<Long, Long> overdueByDep = new HashMap<>();
        for (Object[] row : applicationRepository.countOverdueByDepartment()) {
            overdueByDep.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }

        Map<Long, long[]> counts = new LinkedHashMap<>();   // [pending, approved, rejected]
        Map<Long, String> names = new HashMap<>();
        for (Object[] row : applicationRepository.countByDepartmentAndStatus()) {
            Long depId = ((Number) row[0]).longValue();
            names.put(depId, (String) row[1]);
            long[] c = counts.computeIfAbsent(depId, k -> new long[3]);
            long n = ((Number) row[3]).longValue();
            switch ((Applicationstatus) row[2]) {
                case PENDING -> c[0] += n;
                case APPROVED -> c[1] += n;
                case REJECTED -> c[2] += n;
            }
        }
        List<DepartmentStats> byDepartment = new ArrayList<>();
        counts.forEach((depId, c) -> byDepartment.add(new DepartmentStats(
                depId, names.get(depId), c[0], c[1], c[2], overdueByDep.getOrDefault(depId, 0L))));

        // Μέσος χρόνος απόφασης σε ώρες
        long decided = 0;
        long totalSeconds = 0;
        for (Object[] row : applicationRepository.findDecisionTimes()) {
            Instant submitted = (Instant) row[0];
            Instant decidedAt = (Instant) row[1];
            if (submitted != null && decidedAt != null) {
                totalSeconds += Duration.between(submitted, decidedAt).getSeconds();
                decided++;
            }
        }
        Double avgHours = decided == 0 ? null : totalSeconds / 3600.0 / decided;

        long overdueTotal = overdueByDep.values().stream().mapToLong(Long::longValue).sum();

        Map<Problemstatus, Long> reports = new EnumMap<>(Problemstatus.class);
        for (Problemstatus s : Problemstatus.values()) {
            reports.put(s, 0L);
        }
        for (Object[] row : reportRepository.countByStatus()) {
            reports.put((Problemstatus) row[0], ((Number) row[1]).longValue());
        }

        return new Statistics(byStatus, byDepartment, avgHours, overdueTotal, reports);
    }

    // ------------------------------------------------------------------ βοηθητικά

    private ApplicationType saveType(ApplicationType type) {
        try {
            return typeRepository.save(type);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            // ταυτόχρονη δημιουργία ίδιου ονόματος: το UNIQUE της βάσης κρίνει
            throw new ConflictException("Υπάρχει ήδη τύπος αιτήματος με αυτό το όνομα.", e);
        }
    }

    private String checkedMitosId(String mitosId) {
        String id = trimToNull(mitosId);
        if (id != null) {
            catalogService.verifyMitosCode(id); // 400 αν δεν υπάρχει, 503 αν το MITOS δεν απαντά
        }
        return id;
    }

    private ApplicationType type(Long typeId) {
        return typeRepository.findById(typeId)
                .orElseThrow(() -> new NotFoundException("Ο τύπος αιτήματος δεν βρέθηκε."));
    }

    private Department department(Long departmentId) {
        if (departmentId == null) {
            throw new BusinessRuleException("Επιλέξτε τμήμα.");
        }
        return departmentRepository.findById(departmentId)
                .orElseThrow(() -> new NotFoundException("Το τμήμα δεν βρέθηκε.")); // UC-14
    }

    private static int deadline(Integer value, int fallback) {
        int d = value == null ? fallback : value;
        if (d < 1 || d > 365) {
            throw new BusinessRuleException("Η προθεσμία πρέπει να είναι 1-365 ημέρες.");
        }
        return d;
    }

    private static String required(String value, String field) {
        String v = trimToNull(value);
        if (v == null) {
            throw new BusinessRuleException(field + " είναι υποχρεωτικό.");
        }
        if (v.length() > 200) {
            throw new BusinessRuleException(field + " υπερβαίνει τους 200 χαρακτήρες.");
        }
        return v;
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
