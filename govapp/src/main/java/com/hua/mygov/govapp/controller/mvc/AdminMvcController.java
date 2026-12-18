package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.model.entity.ApplicationType;
import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.ServiceSchedule;
import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.security.CurrentUserProvider;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.features.admin.ApplicationTypeAdminService;
import com.hua.mygov.govapp.core.service.features.admin.DepartmentAdminService;
import com.hua.mygov.govapp.core.service.features.admin.DocumentRequirementAdminService;
import com.hua.mygov.govapp.core.service.features.admin.StaffAccountService;
import com.hua.mygov.govapp.core.service.features.admin.StatisticsService;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ApplicationTypeCommand;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.RequirementCommand;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ScheduleEntryCommand;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.StaffAccountCommand;
import com.hua.mygov.govapp.core.service.model.ServiceResults.MitosImportResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * MVC Controller διαχείρισης: στατιστικά, υπηρεσίες, τμήματα, λογαριασμοί προσωπικού (admin/dashboard)
 * και επεξεργασία υπηρεσίας με τα δικαιολογητικά της (admin/type-form). Μόνο για ROLE_ADMIN.
 * Ωράριο ραντεβού ανά τμήμα: admin/schedule (UC-15).
 * Τα σφάλματα των απλών POST (409, 400, 503) τα χειρίζεται το MvcExceptionControllerAdvice:
 * flash μήνυμα και επιστροφή στη σελίδα που έκανε το POST.
 */
@Controller
@RequestMapping("/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminMvcController {

    private final DepartmentAdminService departmentAdminService;
    private final ApplicationTypeAdminService applicationTypeAdminService;
    private final DocumentRequirementAdminService documentRequirementAdminService;
    private final StaffAccountService staffAccountService;
    private final StatisticsService statisticsService;
    private final CurrentUserProvider currentUserProvider;

    public AdminMvcController(final DepartmentAdminService departmentAdminService,
                              final ApplicationTypeAdminService applicationTypeAdminService,
                              final DocumentRequirementAdminService documentRequirementAdminService,
                              final StaffAccountService staffAccountService,
                              final StatisticsService statisticsService,
                              final CurrentUserProvider currentUserProvider) {
        if (departmentAdminService == null) throw new NullPointerException();
        if (applicationTypeAdminService == null) throw new NullPointerException();
        if (documentRequirementAdminService == null) throw new NullPointerException();
        if (staffAccountService == null) throw new NullPointerException();
        if (statisticsService == null) throw new NullPointerException();
        if (currentUserProvider == null) throw new NullPointerException();
        this.departmentAdminService = departmentAdminService;
        this.applicationTypeAdminService = applicationTypeAdminService;
        this.documentRequirementAdminService = documentRequirementAdminService;
        this.staffAccountService = staffAccountService;
        this.statisticsService = statisticsService;
        this.currentUserProvider = currentUserProvider;
    }

    public record CreateTypeForm(
            @NotBlank(message = "Το όνομα της υπηρεσίας είναι υποχρεωτικό")
            @Size(max = 200, message = "Έως 200 χαρακτήρες") String name,
            String description,
            @NotNull(message = "Επιλέξτε τμήμα") Long departmentId,
            String mitosId,
            @NotNull(message = "Ορίστε προθεσμία")
            @Min(value = 1, message = "Τουλάχιστον 1 ημέρα")
            @Max(value = 365, message = "Έως 365 ημέρες") Integer deadlineDays
    ) {}

    public record CreateStaffForm(
            @NotBlank(message = "Το όνομα χρήστη είναι υποχρεωτικό")
            @Size(max = 50, message = "Έως 50 χαρακτήρες") String username,
            @NotBlank(message = "Το email είναι υποχρεωτικό")
            @Email(message = "Γράψτε το email στη μορφή onoma@example.gr") String email,
            @NotBlank(message = "Ο κωδικός είναι υποχρεωτικός")
            @Size(min = 8, max = 72, message = "Ο κωδικός πρέπει να έχει 8 έως 72 χαρακτήρες") String password,
            @NotNull(message = "Επιλέξτε ρόλο") Role role,
            Long departmentId // υποχρεωτικό όταν role == EMPLOYEE (ελέγχεται στο StaffAccountService)
    ) {}

    @GetMapping
    public String dashboard(final Model model) {
        this.populateDashboard(model);
        return "admin/dashboard";
    }

    @PostMapping("/departments")
    public String createDepartment(@RequestParam(required = false) final String name,
                                   @RequestParam(required = false) final String description,
                                   final RedirectAttributes redirect) {
        final long adminId = this.currentUserProvider.requiredAdminId();
        final Department created = this.departmentAdminService.createDepartment(adminId, name, description);
        redirect.addFlashAttribute("successMessage", "Δημιουργήθηκε το τμήμα «" + created.getName() + "».");
        return "redirect:/admin#departments";
    }

    @PostMapping("/types")
    public String createApplicationType(@Valid @ModelAttribute("typeForm") final CreateTypeForm form,
                                        final BindingResult bindingResult,
                                        final RedirectAttributes redirect,
                                        final Model model) {
        final long adminId = this.currentUserProvider.requiredAdminId();
        if (bindingResult.hasErrors()) {
            model.addAttribute("errorMessage", "Ελέγξτε τα στοιχεία της νέας υπηρεσίας.");
            this.populateDashboard(model);
            return "admin/dashboard";
        }
        try {
            final ApplicationType created = this.applicationTypeAdminService.createApplicationType(
                    adminId, new ApplicationTypeCommand(
                    form.name(), form.description(), form.departmentId(), form.mitosId(), form.deadlineDays()));
            redirect.addFlashAttribute("successMessage", "Η υπηρεσία «" + created.getName()
                    + "» δημιουργήθηκε. Προσθέστε τώρα τα δικαιολογητικά της.");
            return "redirect:/admin/types/" + created.getId();
        } catch (ConflictException | BusinessRuleException | NotFoundException e) {
            model.addAttribute("errorMessage", e.getMessage());
            this.populateDashboard(model);
            return "admin/dashboard";
        }
    }

    // ------------------------------------------------------------------ Επεξεργασία υπηρεσίας (UC-13)

    @GetMapping("/types/{id}")
    public String editType(@PathVariable final Long id, final Model model) {
        final long adminId = this.currentUserProvider.requiredAdminId();
        final ApplicationType type = this.applicationTypeAdminService.getType(adminId, id);
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", new CreateTypeForm(type.getName(), type.getDescription(),
                    type.getDepartment() != null ? type.getDepartment().getId() : null,
                    type.getMitosId(), type.getDeadlineDays()));
        }
        this.populateTypeForm(model, adminId, type);
        return "admin/type-form";
    }

    @PostMapping("/types/{id}")
    public String updateType(@PathVariable final Long id,
                             @Valid @ModelAttribute("form") final CreateTypeForm form,
                             final BindingResult bindingResult,
                             final RedirectAttributes redirect,
                             final Model model) {
        final long adminId = this.currentUserProvider.requiredAdminId();
        if (bindingResult.hasErrors()) {
            model.addAttribute("errorMessage", "Ελέγξτε τα στοιχεία της υπηρεσίας.");
            this.populateTypeForm(model, adminId, this.applicationTypeAdminService.getType(adminId, id));
            return "admin/type-form";
        }
        try {
            // κενό mitosId = αφαίρεση κωδικού· το service ελέγχει με GET στο MITOS όποιον κωδικό δοθεί
            this.applicationTypeAdminService.updateApplicationType(adminId, id, new ApplicationTypeCommand(
                    form.name(), form.description() == null ? "" : form.description(), form.departmentId(),
                    form.mitosId() == null ? "" : form.mitosId(), form.deadlineDays()));
            redirect.addFlashAttribute("successMessage", "Οι αλλαγές αποθηκεύτηκαν.");
            return "redirect:/admin/types/" + id;
        } catch (ConflictException | BusinessRuleException | NotFoundException e) {
            model.addAttribute("errorMessage", e.getMessage());
            this.populateTypeForm(model, adminId, this.applicationTypeAdminService.getType(adminId, id));
            return "admin/type-form";
        }
    }

    @PostMapping("/types/{id}/requirements")
    public String addRequirement(@PathVariable final Long id,
                                 @RequestParam(required = false) final String name,
                                 @RequestParam(defaultValue = "false") final boolean mandatory,
                                 @RequestParam(required = false) final String instructions,
                                 final RedirectAttributes redirect) {
        final long adminId = this.currentUserProvider.requiredAdminId();
        this.documentRequirementAdminService.addRequirement(
                adminId, id, new RequirementCommand(name, mandatory, instructions));
        redirect.addFlashAttribute("successMessage", "Προστέθηκε το δικαιολογητικό «" + name.trim() + "».");
        return "redirect:/admin/types/" + id + "#requirements";
    }

    /** GET στο MITOS και μετατροπή των δικαιολογητικών της διαδικασίας σε απαιτήσεις του τύπου. */
    @PostMapping("/types/{id}/requirements/mitos")
    public String importRequirementsFromMitos(@PathVariable final Long id, final RedirectAttributes redirect) {
        final long adminId = this.currentUserProvider.requiredAdminId();
        final MitosImportResult result = this.documentRequirementAdminService.importRequirementsFromMitos(adminId, id);
        final String skipped = result.skipped() > 0 ? " " + result.skipped() + " υπήρχαν ήδη και παραλείφθηκαν." : "";
        if (result.added() == 0) {
            redirect.addFlashAttribute("infoMessage", "Δεν βρέθηκαν νέα δικαιολογητικά στο MITOS." + skipped);
        } else {
            redirect.addFlashAttribute("successMessage", "Προστέθηκαν " + result.added()
                    + " δικαιολογητικά από το MITOS." + skipped
                    + " Ελέγξτε ποια είναι υποχρεωτικά και σβήστε όσα δεν χρειάζονται.");
        }
        return "redirect:/admin/types/" + id + "#requirements";
    }

    @PostMapping("/requirements/{id}/delete")
    public String removeRequirement(@PathVariable final Long id, final RedirectAttributes redirect) {
        final long adminId = this.currentUserProvider.requiredAdminId();
        final Long typeId = this.documentRequirementAdminService.removeRequirement(adminId, id);
        redirect.addFlashAttribute("successMessage", "Το δικαιολογητικό αφαιρέθηκε.");
        return "redirect:/admin/types/" + typeId + "#requirements";
    }

    @PostMapping("/types/{id}/active")
    public String toggleTypeActive(@PathVariable final Long id,
                                   @RequestParam final boolean active,
                                   final RedirectAttributes redirect) {
        final long adminId = this.currentUserProvider.requiredAdminId();
        this.applicationTypeAdminService.setActive(adminId, id, active);
        redirect.addFlashAttribute("successMessage",
                active ? "Η υπηρεσία ενεργοποιήθηκε." : "Η υπηρεσία απενεργοποιήθηκε.");
        return "redirect:/admin#types";
    }

    @PostMapping("/staff")
    public String createStaffAccount(@Valid @ModelAttribute("staffForm") final CreateStaffForm form,
                                     final BindingResult bindingResult,
                                     final RedirectAttributes redirect,
                                     final Model model) {
        final long adminId = this.currentUserProvider.requiredAdminId();
        if (bindingResult.hasErrors()) {
            model.addAttribute("errorMessage", "Ελέγξτε τα στοιχεία του λογαριασμού.");
            this.populateDashboard(model);
            return "admin/dashboard";
        }
        try {
            final User created = this.staffAccountService.createStaffAccount(adminId, new StaffAccountCommand(
                    form.username(), form.email(), form.password(), form.role(), form.departmentId()));
            redirect.addFlashAttribute("successMessage",
                    "Δημιουργήθηκε ο λογαριασμός «" + created.getUsername() + "».");
            return "redirect:/admin#staff";
        } catch (ConflictException | BusinessRuleException | NotFoundException e) {
            model.addAttribute("errorMessage", e.getMessage());
            this.populateDashboard(model);
            return "admin/dashboard";
        }
    }

    // ------------------------------------------------------------------ Ωράριο ραντεβού τμήματος (UC-15)

    /** Προεπιλογές για ημέρα χωρίς ωράριο, ώστε ο admin να τη «ανοίγει» με ένα κλικ. */
    static final LocalTime DEFAULT_OPEN = LocalTime.of(9, 0);
    static final LocalTime DEFAULT_CLOSE = LocalTime.of(13, 0);
    static final int DEFAULT_SLOT_MINUTES = 30;

    /** Μία γραμμή του admin/schedule.html (μία ανά ημέρα, Δευτέρα έως Κυριακή). */
    public record ScheduleRow(DayOfWeek dayOfWeek, String label, boolean open,
                              LocalTime openTime, LocalTime closeTime, int slotMinutes) {}

    /** Ό,τι στέλνει η φόρμα: entries[i].dayOfWeek, .open, .openTime, .closeTime, .slotMinutes. */
    public static class ScheduleForm {
        private List<ScheduleEntryForm> entries = new ArrayList<>();

        public List<ScheduleEntryForm> getEntries() {
            return this.entries;
        }

        public void setEntries(final List<ScheduleEntryForm> entries) {
            this.entries = entries == null ? new ArrayList<>() : entries;
        }
    }

    /** Μία ημέρα της φόρμας. Κλειστή ημέρα (open = false) δεν αποθηκεύεται, ό,τι ώρες κι αν έχει. */
    public static class ScheduleEntryForm {
        private DayOfWeek dayOfWeek;
        private boolean open;
        @DateTimeFormat(pattern = "HH:mm")
        private LocalTime openTime;
        @DateTimeFormat(pattern = "HH:mm")
        private LocalTime closeTime;
        private Integer slotMinutes;

        public DayOfWeek getDayOfWeek() { return this.dayOfWeek; }
        public void setDayOfWeek(final DayOfWeek dayOfWeek) { this.dayOfWeek = dayOfWeek; }
        public boolean isOpen() { return this.open; }
        public void setOpen(final boolean open) { this.open = open; }
        public LocalTime getOpenTime() { return this.openTime; }
        public void setOpenTime(final LocalTime openTime) { this.openTime = openTime; }
        public LocalTime getCloseTime() { return this.closeTime; }
        public void setCloseTime(final LocalTime closeTime) { this.closeTime = closeTime; }
        public Integer getSlotMinutes() { return this.slotMinutes; }
        public void setSlotMinutes(final Integer slotMinutes) { this.slotMinutes = slotMinutes; }
    }

    @GetMapping("/departments/{id}/schedule")
    public String scheduleForm(@PathVariable final Long id, final Model model) {
        final Department department = this.departmentAdminService.getDepartment(id);
        final List<ServiceSchedule> schedule = this.departmentAdminService.getSchedule(id);
        final Map<DayOfWeek, List<ServiceSchedule>> byDay = schedule.stream()
                .collect(Collectors.groupingBy(ServiceSchedule::getDayOfWeek));
        final List<ScheduleRow> rows = new ArrayList<>();
        for (final DayOfWeek day : DayOfWeek.values()) {
            final List<ServiceSchedule> intervals = byDay.getOrDefault(day, List.of());
            if (intervals.isEmpty()) {
                rows.add(closedRow(day));
            } else {
                final ServiceSchedule first = intervals.get(0); // ταξινομημένα κατά ώρα έναρξης
                rows.add(new ScheduleRow(day, DepartmentAdminService.dayLabel(day), true,
                        first.getOpenTime(), first.getCloseTime(), first.getSlotMinutes()));
            }
        }
        if (byDay.values().stream().anyMatch(list -> list.size() > 1)) {
            model.addAttribute("infoMessage", "Κάποιες ημέρες έχουν περισσότερα από ένα διαστήματα. Η φόρμα δείχνει "
                    + "το πρώτο· με την αποθήκευση κρατιέται ένα διάστημα ανά ημέρα.");
        }
        this.populateSchedule(model, department, rows);
        return "admin/schedule";
    }

    @PostMapping("/departments/{id}/schedule")
    public String saveSchedule(@PathVariable final Long id,
                               @ModelAttribute("scheduleForm") final ScheduleForm form,
                               final BindingResult bindingResult,
                               final RedirectAttributes redirect,
                               final Model model) {
        final long adminId = this.currentUserProvider.requiredAdminId();
        final Department department = this.departmentAdminService.getDepartment(id);
        if (bindingResult.hasErrors()) {
            model.addAttribute("errorMessage", "Ελέγξτε τις ώρες: γράψτε τις στη μορφή ΩΩ:ΛΛ (π.χ. 09:00).");
            this.populateSchedule(model, department, rowsFrom(form));
            return "admin/schedule";
        }
        final List<ScheduleEntryCommand> entries = form.getEntries().stream()
                .filter(e -> e.isOpen() && e.getDayOfWeek() != null)
                .map(e -> new ScheduleEntryCommand(e.getDayOfWeek(), e.getOpenTime(), e.getCloseTime(),
                        e.getSlotMinutes() == null ? 0 : e.getSlotMinutes()))
                .toList();
        try {
            this.departmentAdminService.setSchedule(adminId, id, entries);
        } catch (BusinessRuleException e) {
            // Τίποτα δεν αποθηκεύτηκε (μία συναλλαγή). Ξαναδείχνουμε τη φόρμα με ό,τι έγραψε ο admin.
            model.addAttribute("errorMessage", e.getMessage() + " Το ωράριο δεν άλλαξε.");
            this.populateSchedule(model, department, rowsFrom(form));
            return "admin/schedule";
        }
        redirect.addFlashAttribute("successMessage", entries.isEmpty()
                ? "Το τμήμα «" + department.getName() + "» δεν δέχεται πλέον ραντεβού (όλες οι ημέρες κλειστές)."
                : "Το ωράριο του τμήματος «" + department.getName() + "» αποθηκεύτηκε.");
        return "redirect:/admin/departments/" + id + "/schedule";
    }

    /** Οι γραμμές όπως τις έστειλε ο admin, για να μη χαθεί τίποτα όταν ξαναδείχνουμε τη φόρμα μετά από σφάλμα. */
    static List<ScheduleRow> rowsFrom(final ScheduleForm form) {
        final Map<DayOfWeek, ScheduleEntryForm> sent = form.getEntries().stream()
                .filter(e -> e.getDayOfWeek() != null)
                .collect(Collectors.toMap(ScheduleEntryForm::getDayOfWeek, Function.identity(), (a, b) -> a));
        final List<ScheduleRow> rows = new ArrayList<>();
        for (final DayOfWeek day : DayOfWeek.values()) {
            final ScheduleEntryForm e = sent.get(day);
            if (e == null) {
                rows.add(closedRow(day));
            } else {
                rows.add(new ScheduleRow(day, DepartmentAdminService.dayLabel(day), e.isOpen(),
                        e.getOpenTime() != null ? e.getOpenTime() : DEFAULT_OPEN,
                        e.getCloseTime() != null ? e.getCloseTime() : DEFAULT_CLOSE,
                        e.getSlotMinutes() != null ? e.getSlotMinutes() : DEFAULT_SLOT_MINUTES));
            }
        }
        return rows;
    }

    private static ScheduleRow closedRow(final DayOfWeek day) {
        return new ScheduleRow(day, DepartmentAdminService.dayLabel(day), false,
                DEFAULT_OPEN, DEFAULT_CLOSE, DEFAULT_SLOT_MINUTES);
    }

    private void populateSchedule(final Model model, final Department department, final List<ScheduleRow> rows) {
        model.addAttribute("pageTitle", "Ωράριο " + department.getName());
        model.addAttribute("department", department);
        model.addAttribute("rows", rows);
    }

    private void populateTypeForm(final Model model, final long adminId, final ApplicationType type) {
        model.addAttribute("pageTitle", type.getName());
        model.addAttribute("type", type);
        model.addAttribute("departments", this.departmentAdminService.listDepartments());
        model.addAttribute("requirements",
                this.documentRequirementAdminService.listRequirements(adminId, type.getId()));
    }

    /** Γεμίζει όλη τη σελίδα. Καλείται και όταν ξαναδείχνουμε μια φόρμα μετά από σφάλμα, ώστε να μη χάνονται δεδομένα. */
    private void populateDashboard(final Model model) {
        final long adminId = this.currentUserProvider.requiredAdminId();
        model.addAttribute("pageTitle", "Διαχείριση");
        model.addAttribute("stats", this.statisticsService.statistics(adminId));
        model.addAttribute("departments", this.departmentAdminService.listDepartments());
        model.addAttribute("types", this.applicationTypeAdminService.listAllTypes(adminId));
        if (!model.containsAttribute("typeForm")) {
            model.addAttribute("typeForm", new CreateTypeForm("", "", null, "", 30));
        }
        if (!model.containsAttribute("staffForm")) {
            model.addAttribute("staffForm", new CreateStaffForm("", "", "", Role.EMPLOYEE, null));
        }
    }
}
