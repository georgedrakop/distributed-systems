package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.service.AppointmentService;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.BookAppointmentCommand;
import com.hua.mygov.govapp.core.service.model.ServiceResults.Slot;
import jakarta.validation.Valid;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.NotNull;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * MVC Controller για τα ραντεβού (σελίδες Thymeleaf).
 * Καλεί αποκλειστικά το AppointmentService για επιχειρησιακή λογική, συναλλαγές και κανόνες BR-04 / BR-05.
 */
@Controller
@RequestMapping("/appointments")
public class AppointmentMvcController {

    private final AppointmentService appointmentService;

    // Constructor injection του AppointmentService (όχι Repository)
    public AppointmentMvcController(AppointmentService appointmentService) {
        this.appointmentService = appointmentService;
    }

    /**
     * Αντικείμενο φόρμας για κράτηση νέου ραντεβού από πολίτη (UC-07).
     */
    public record BookAppointmentForm(
            @NotNull(message = "Επιλέξτε υπηρεσία/τμήμα") Long departmentId,
            @NotNull(message = "Επιλέξτε ημερομηνία")
            @FutureOrPresent(message = "Η ημερομηνία δεν μπορεί να είναι στο παρελθόν")
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @NotNull(message = "Επιλέξτε ώρα έναρξης")
            @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime startTime,
            Long applicationId // Προαιρετική σύνδεση με υφιστάμενο αίτημα του πολίτη
    ) {}

    /**
     * Εμφανίζει τα ραντεβού του συνδεδεμένου πολίτη και (αν δοθούν departmentId + date)
     * τα διαθέσιμα slots για νέα κράτηση.
     */
    @GetMapping
    public String myAppointments(
            @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            Principal principal,
            Model model
    ) {
        model.addAttribute("pageTitle", "Τα Ραντεβού μου");
        model.addAttribute("selectedDepartmentId", departmentId);
        model.addAttribute("selectedDate", date);

        // Αν δεν έχει ήδη μπει bookForm (π.χ. μετά από σφάλμα validation), βάζουμε άδεια φόρμα
        if (!model.containsAttribute("bookForm")) {
            model.addAttribute("bookForm", new BookAppointmentForm(departmentId, date, null, null));
        }

        try {
            Long citizenId = resolveCurrentUserId(principal);
            model.addAttribute("appointments", appointmentService.getMyAppointments(citizenId));

            // Αναζήτηση διαθέσιμων slots μόνο όταν ο χρήστης έχει επιλέξει τμήμα και ημερομηνία
            if (departmentId != null && date != null) {
                List<Slot> slots = appointmentService.availableSlots(departmentId, date);
                model.addAttribute("availableSlots", slots);
            }
        } catch (NotFoundException | BusinessRuleException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
        }

        return "appointments/list";
    }

    /**
     * Υποβολή κράτησης ραντεβού από πολίτη (POST /appointments/book).
     */
    @PostMapping("/book")
    public String bookAppointment(
            @Valid @ModelAttribute("bookForm") BookAppointmentForm form,
            BindingResult bindingResult,
            Principal principal,
            RedirectAttributes redirectAttributes,
            Model model
    ) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("pageTitle", "Τα Ραντεβού μου");
            model.addAttribute("errorMessage", "Ελέγξτε τα στοιχεία της κράτησης.");
            return "appointments/list";
        }

        try {
            Long citizenId = resolveCurrentUserId(principal);
            BookAppointmentCommand cmd = new BookAppointmentCommand(
                    form.departmentId(),
                    form.date(),
                    form.startTime(),
                    form.applicationId()
            );

            var created = appointmentService.book(citizenId, cmd);
            redirectAttributes.addFlashAttribute(
                    "successMessage",
                    "Το ραντεβού κλείστηκε για " + created.getDate() + " στις " + created.getStartTime() + "."
            );
            return "redirect:/appointments";
        } catch (NotFoundException | ConflictException | BusinessRuleException ex) {
            // Εμφανίζει καθαρά π.χ. σύγκρουση slot (409 -> ConflictException) ή εκτός ωραρίου (BusinessRuleException)
            model.addAttribute("pageTitle", "Τα Ραντεβού μου");
            model.addAttribute("errorMessage", ex.getMessage());
            return "appointments/list";
        }
    }

    /**
     * Ακύρωση μελλοντικού ραντεβού από τον πολίτη (POST /appointments/{id}/cancel).
     */
    @PostMapping("/{id}/cancel")
    public String cancelByCitizen(
            @PathVariable Long id,
            Principal principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Long citizenId = resolveCurrentUserId(principal);
            appointmentService.cancelByCitizen(citizenId, id);
            redirectAttributes.addFlashAttribute("successMessage", "Το ραντεβού ακυρώθηκε.");
        } catch (NotFoundException | ConflictException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/appointments";
    }

    // ------------------------------------------------------------------ Διαχείριση Υπαλλήλου (UC-12)

    /**
     * Λίστα ραντεβού τμήματος για υπάλληλο (GET /appointments/department).
     */
    @GetMapping("/department")
    public String departmentAppointments(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            Principal principal,
            Model model
    ) {
        model.addAttribute("pageTitle", "Ραντεβού Τμήματος");
        model.addAttribute("selectedDate", date);

        try {
            Long employeeId = resolveCurrentUserId(principal);
            model.addAttribute("appointments", appointmentService.listForDepartment(employeeId, date));
        } catch (NotFoundException | BusinessRuleException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
        }

        return "appointments/department";
    }

    /**
     * Ολοκλήρωση ραντεβού από υπάλληλο (UC-12).
     */
    @PostMapping("/{id}/complete")
    public String completeAppointment(
            @PathVariable Long id,
            Principal principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Long employeeId = resolveCurrentUserId(principal);
            appointmentService.complete(employeeId, id);
            redirectAttributes.addFlashAttribute("successMessage", "Το ραντεβού σημειώθηκε ως ολοκληρωμένο.");
        } catch (NotFoundException | ConflictException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/appointments/department";
    }

    /**
     * Σήμανση μη προσέλευσης (NO_SHOW) από υπάλληλο (UC-12).
     */
    @PostMapping("/{id}/no-show")
    public String markNoShow(
            @PathVariable Long id,
            Principal principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Long employeeId = resolveCurrentUserId(principal);
            appointmentService.markNoShow(employeeId, id);
            redirectAttributes.addFlashAttribute("successMessage", "Το ραντεβού σημειώθηκε ως μη προσέλευση (NO_SHOW).");
        } catch (NotFoundException | ConflictException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/appointments/department";
    }

    /**
     * Ακύρωση ραντεβού από υπάλληλο με υποχρεωτική αιτιολογία (BR-05).
     */
    @PostMapping("/{id}/staff-cancel")
    public String cancelByEmployee(
            @PathVariable Long id,
            @RequestParam(required = false) String reason,
            Principal principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Long employeeId = resolveCurrentUserId(principal);
            appointmentService.cancelByEmployee(employeeId, id, reason);
            redirectAttributes.addFlashAttribute("successMessage", "Το ραντεβού ακυρώθηκε από τον υπάλληλο.");
        } catch (NotFoundException | ConflictException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/appointments/department";
    }

    // ------------------------------------------------------------------ Βοηθητικό

    /**
     * Επιστρέφει το ID του τρέχοντος συνδεδεμένου χρήστη.
     * Προσάρμοσέ το στον δικό σας CustomUserDetails ή UserRepository lookup μέσω principal.getName().
     */
    private Long resolveCurrentUserId(Principal principal) {
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            throw new BusinessRuleException("Απαιτείται σύνδεση χρήστη.");
        }
        // Αν έχετε δικό σας UserDetails με getId() ή μέθοδο εύρεσης ID από username:
        // return userService.findIdByUsername(principal.getName());
        throw new BusinessRuleException(
                "Συνδέστε το resolveCurrentUserId με το ID του χρήστη '" + principal.getName() + "'."
        );
    }
}