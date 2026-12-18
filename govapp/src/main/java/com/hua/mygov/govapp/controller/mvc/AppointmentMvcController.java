package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.model.entity.Appointment;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.security.CurrentUserProvider;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.features.admin.DepartmentAdminService;
import com.hua.mygov.govapp.core.service.features.appointment.AppointmentService;
import com.hua.mygov.govapp.core.service.features.request.RequestService;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.BookAppointmentCommand;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.NotNull;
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

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * MVC Controller για τα ραντεβού: κράτηση/ακύρωση από πολίτη και διαχείριση ημέρας από υπάλληλο.
 * Καλεί αποκλειστικά services. Ρόλοι με @PreAuthorize, τρέχων χρήστης από το CurrentUserProvider.
 */
@Controller
@RequestMapping("/appointments")
public class AppointmentMvcController {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final AppointmentService appointmentService;
    private final DepartmentAdminService departmentAdminService;
    private final RequestService requestService;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    public AppointmentMvcController(final AppointmentService appointmentService,
                                    final DepartmentAdminService departmentAdminService,
                                    final RequestService requestService,
                                    final CurrentUserProvider currentUserProvider,
                                    final Clock clock) {
        if (appointmentService == null) throw new NullPointerException();
        if (departmentAdminService == null) throw new NullPointerException();
        if (requestService == null) throw new NullPointerException();
        if (currentUserProvider == null) throw new NullPointerException();
        if (clock == null) throw new NullPointerException();
        this.appointmentService = appointmentService;
        this.departmentAdminService = departmentAdminService;
        this.requestService = requestService;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
    }

    public record BookAppointmentForm(
            @NotNull(message = "Επιλέξτε τμήμα") Long departmentId,
            @NotNull(message = "Επιλέξτε ημερομηνία")
            @FutureOrPresent(message = "Η ημερομηνία δεν μπορεί να είναι στο παρελθόν")
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @NotNull(message = "Επιλέξτε ώρα")
            @DateTimeFormat(pattern = "HH:mm") LocalTime startTime,
            Long applicationId // προαιρετική σύνδεση με αίτημα του πολίτη
    ) {}

    // ------------------------------------------------------------------ Πολίτης

    /** Τα ραντεβού μου και κράτηση. Με ?departmentId=&date= εμφανίζονται οι ελεύθερες ώρες. */
    @GetMapping
    @PreAuthorize("hasRole('CITIZEN')")
    public String myAppointments(
            @RequestParam(required = false) final Long departmentId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate date,
            final Model model) {
        final long citizenId = this.currentUserProvider.requiredCitizenId();
        if (!model.containsAttribute("bookForm")) {
            model.addAttribute("bookForm", new BookAppointmentForm(departmentId, date, null, null));
        }
        this.populateCitizenPage(model, citizenId, departmentId, date);
        return "appointments/list";
    }

    @PostMapping("/book")
    @PreAuthorize("hasRole('CITIZEN')")
    public String bookAppointment(@Valid @ModelAttribute("bookForm") final BookAppointmentForm form,
                                  final BindingResult bindingResult,
                                  final RedirectAttributes redirect,
                                  final Model model) {
        final long citizenId = this.currentUserProvider.requiredCitizenId();
        if (bindingResult.hasErrors()) {
            model.addAttribute("errorMessage", "Ελέγξτε τα στοιχεία της κράτησης.");
            this.populateCitizenPage(model, citizenId, form.departmentId(), form.date());
            return "appointments/list";
        }
        try {
            final Appointment created = this.appointmentService.book(citizenId, new BookAppointmentCommand(
                    form.departmentId(), form.date(), form.startTime(), form.applicationId()));
            redirect.addFlashAttribute("successMessage", "Το ραντεβού κλείστηκε για "
                    + created.getDate().format(DAY) + " στις " + created.getStartTime().format(TIME) + ".");
            return "redirect:/appointments";
        } catch (ConflictException | BusinessRuleException | NotFoundException e) {
            // Π.χ. η ώρα κλείστηκε μόλις από άλλον: ξαναδείχνουμε τις ελεύθερες ώρες της ίδιας ημέρας
            model.addAttribute("errorMessage", e.getMessage());
            this.populateCitizenPage(model, citizenId, form.departmentId(), form.date());
            return "appointments/list";
        }
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasRole('CITIZEN')")
    public String cancelByCitizen(@PathVariable final Long id, final RedirectAttributes redirect) {
        final long citizenId = this.currentUserProvider.requiredCitizenId();
        this.appointmentService.cancelByCitizen(citizenId, id);
        redirect.addFlashAttribute("successMessage", "Το ραντεβού ακυρώθηκε.");
        return "redirect:/appointments";
    }

    // ------------------------------------------------------------------ Υπάλληλος

    /** Ραντεβού του τμήματος για μία ημέρα (χωρίς ?date= η σημερινή). */
    @GetMapping("/department")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public String departmentAppointments(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate date,
            final Model model) {
        final long employeeId = this.currentUserProvider.requiredEmployeeId();
        final LocalDate day = date != null ? date : LocalDate.now(this.clock);
        model.addAttribute("pageTitle", "Ραντεβού τμήματος");
        model.addAttribute("selectedDate", day);
        model.addAttribute("appointments", this.appointmentService.listForDepartment(employeeId, day));
        return "appointments/department";
    }

    @PostMapping("/{id}/complete")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public String completeAppointment(@PathVariable final Long id, final HttpServletRequest request,
                                      final RedirectAttributes redirect) {
        final long employeeId = this.currentUserProvider.requiredEmployeeId();
        this.appointmentService.complete(employeeId, id);
        redirect.addFlashAttribute("successMessage", "Το ραντεβού σημειώθηκε ως ολοκληρωμένο.");
        return Redirects.back(request, "/appointments/department");
    }

    @PostMapping("/{id}/no-show")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public String markNoShow(@PathVariable final Long id, final HttpServletRequest request,
                             final RedirectAttributes redirect) {
        final long employeeId = this.currentUserProvider.requiredEmployeeId();
        this.appointmentService.markNoShow(employeeId, id);
        redirect.addFlashAttribute("successMessage", "Σημειώθηκε ότι ο πολίτης δεν προσήλθε.");
        return Redirects.back(request, "/appointments/department");
    }

    @PostMapping("/{id}/staff-cancel")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public String cancelByEmployee(@PathVariable final Long id,
                                   @RequestParam(required = false) final String reason,
                                   final HttpServletRequest request,
                                   final RedirectAttributes redirect) {
        final long employeeId = this.currentUserProvider.requiredEmployeeId();
        this.appointmentService.cancelByEmployee(employeeId, id, reason);
        redirect.addFlashAttribute("successMessage", "Το ραντεβού ακυρώθηκε.");
        return Redirects.back(request, "/appointments/department");
    }

    // ------------------------------------------------------------------ Βοηθητικά

    /** Γεμίζει τη σελίδα appointments/list. Χρησιμοποιείται και όταν ξαναδείχνουμε τη φόρμα μετά από σφάλμα. */
    private void populateCitizenPage(final Model model, final long citizenId,
                                     final Long departmentId, final LocalDate date) {
        model.addAttribute("pageTitle", "Τα ραντεβού μου");
        model.addAttribute("appointments", this.appointmentService.getMyAppointments(citizenId));
        model.addAttribute("departments", this.departmentAdminService.listDepartments());
        model.addAttribute("applications", this.requestService.getMyApplications(citizenId).stream()
                .filter(a -> a.getStatus() == Applicationstatus.PENDING)
                .toList());
        model.addAttribute("selectedDepartmentId", departmentId);
        model.addAttribute("selectedDate", date);
        if (departmentId != null && date != null) {
            try {
                model.addAttribute("availableSlots", this.appointmentService.availableSlots(departmentId, date));
            } catch (BusinessRuleException | NotFoundException e) {
                model.addAttribute("errorMessage", e.getMessage());
            }
        }
    }
}
