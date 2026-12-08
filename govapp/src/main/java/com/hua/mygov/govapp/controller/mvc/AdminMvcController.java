package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.service.AdminService;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.ForbiddenException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ApplicationTypeCommand;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.StaffAccountCommand;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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

import java.security.Principal;

/**
 * MVC Controller για τις σελίδες διαχείρισης του ADMIN (Thymeleaf).
 * Καλεί αποκλειστικά το AdminService και δεν αγγίζει απευθείας Repositories.
 */
@Controller
@RequestMapping("/admin")
public class AdminMvcController {

    private final AdminService adminService;

    // Constructor injection του AdminService
    public AdminMvcController(AdminService adminService) {
        this.adminService = adminService;
    }

    // ------------------------------------------------------------------ Form Records (Validation)

    /** Φόρμα δημιουργίας τύπου αιτήματος (UC-13 / UC-14). */
    public record CreateTypeForm(
            @NotBlank(message = "Το όνομα τύπου είναι υποχρεωτικό")
            @Size(max = 200, message = "Έως 200 χαρακτήρες") String name,
            String description,
            @NotNull(message = "Επιλέξτε τμήμα") Long departmentId,
            String mitosId,
            @Min(value = 1, message = "Τουλάχιστον 1 ημέρα") Integer deadlineDays
    ) {}

    /** Φόρμα δημιουργίας λογαριασμού προσωπικού (ΠΑ-02). */
    public record CreateStaffForm(
            @NotBlank(message = "Το όνομα χρήστη είναι υποχρεωτικό")
            @Size(max = 50, message = "Έως 50 χαρακτήρες") String username,
            @NotBlank(message = "Το email είναι υποχρεωτικό")
            @Email(message = "Μη έγκυρη μορφή email") String email,
            @NotBlank(message = "Ο κωδικός είναι υποχρεωτικός")
            @Size(min = 8, message = "Τουλάχιστον 8 χαρακτήρες") String password,
            @NotNull(message = "Επιλέξτε ρόλο") Role role,
            Long departmentId // Απαιτείται όταν role == EMPLOYEE
    ) {}

    // ------------------------------------------------------------------ Dashboard / Στατιστικά (UC-16)

    /**
     * Κεντρική σελίδα διαχείρισης (/admin) με στατιστικά, τμήματα και τύπους αιτημάτων.
     */
    @GetMapping
    public String dashboard(Principal principal, Model model) {
        model.addAttribute("pageTitle", "Διαχείριση Συστήματος");

        if (!model.containsAttribute("typeForm")) {
            model.addAttribute("typeForm", new CreateTypeForm("", "", null, "", 30));
        }
        if (!model.containsAttribute("staffForm")) {
            model.addAttribute("staffForm", new CreateStaffForm("", "", "", Role.EMPLOYEE, null));
        }

        try {
            Long adminId = resolveCurrentAdminId(principal);
            model.addAttribute("stats", adminService.statistics(adminId));
            model.addAttribute("departments", adminService.listDepartments());
            model.addAttribute("types", adminService.listAllTypes(adminId));
        } catch (ForbiddenException | NotFoundException | BusinessRuleException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
        }

        return "admin/dashboard";
    }

    // ------------------------------------------------------------------ Τμήματα

    /**
     * Δημιουργία νέου τμήματος (POST /admin/departments).
     */
    @PostMapping("/departments")
    public String createDepartment(
            @RequestParam String name,
            @RequestParam(required = false) String description,
            Principal principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Long adminId = resolveCurrentAdminId(principal);
            var created = adminService.createDepartment(adminId, name, description);
            redirectAttributes.addFlashAttribute("successMessage", "Δημιουργήθηκε το τμήμα: " + created.getName());
        } catch (ForbiddenException | ConflictException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/admin";
    }

    // ------------------------------------------------------------------ Τύποι Αιτημάτων (UC-13 / UC-14)

    /**
     * Δημιουργία νέου τύπου αιτήματος (POST /admin/types).
     */
    @PostMapping("/types")
    public String createApplicationType(
            @Valid @ModelAttribute("typeForm") CreateTypeForm form,
            BindingResult bindingResult,
            Principal principal,
            RedirectAttributes redirectAttributes,
            Model model
    ) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("pageTitle", "Διαχείριση Συστήματος");
            model.addAttribute("errorMessage", "Ελέγξτε τα στοιχεία του τύπου αιτήματος.");
            return "admin/dashboard";
        }

        try {
            Long adminId = resolveCurrentAdminId(principal);
            ApplicationTypeCommand cmd = new ApplicationTypeCommand(
                    form.name(),
                    form.description(),
                    form.departmentId(),
                    form.mitosId(),
                    form.deadlineDays()
            );
            adminService.createApplicationType(adminId, cmd);
            redirectAttributes.addFlashAttribute("successMessage", "Ο τύπος αιτήματος δημιουργήθηκε.");
            return "redirect:/admin";
        } catch (ForbiddenException | NotFoundException | ConflictException | BusinessRuleException ex) {
            model.addAttribute("pageTitle", "Διαχείριση Συστήματος");
            model.addAttribute("errorMessage", ex.getMessage());
            return "admin/dashboard";
        }
    }

    /**
     * Ενεργοποίηση / απενεργοποίηση τύπου αιτήματος (POST /admin/types/{id}/active).
     */
    @PostMapping("/types/{id}/active")
    public String toggleTypeActive(
            @PathVariable Long id,
            @RequestParam boolean active,
            Principal principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Long adminId = resolveCurrentAdminId(principal);
            adminService.setActive(adminId, id, active);
            redirectAttributes.addFlashAttribute(
                    "successMessage",
                    active ? "Ο τύπος αιτήματος ενεργοποιήθηκε." : "Ο τύπος αιτήματος απενεργοποιήθηκε."
            );
        } catch (ForbiddenException | NotFoundException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/admin";
    }

    // ------------------------------------------------------------------ Λογαριασμοί Προσωπικού (ΠΑ-02)

    /**
     * Δημιουργία λογαριασμού EMPLOYEE ή ADMIN (POST /admin/staff).
     */
    @PostMapping("/staff")
    public String createStaffAccount(
            @Valid @ModelAttribute("staffForm") CreateStaffForm form,
            BindingResult bindingResult,
            Principal principal,
            RedirectAttributes redirectAttributes,
            Model model
    ) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("pageTitle", "Διαχείριση Συστήματος");
            model.addAttribute("errorMessage", "Ελέγξτε τα στοιχεία λογαριασμού προσωπικού.");
            return "admin/dashboard";
        }

        try {
            Long adminId = resolveCurrentAdminId(principal);
            StaffAccountCommand cmd = new StaffAccountCommand(
                    form.username(),
                    form.email(),
                    form.password(),
                    form.role(),
                    form.departmentId()
            );
            var created = adminService.createStaffAccount(adminId, cmd);
            redirectAttributes.addFlashAttribute(
                    "successMessage",
                    "Δημιουργήθηκε ο λογαριασμός προσωπικού: " + created.getUsername()
            );
            return "redirect:/admin";
        } catch (ForbiddenException | NotFoundException | ConflictException | BusinessRuleException ex) {
            model.addAttribute("pageTitle", "Διαχείριση Συστήματος");
            model.addAttribute("errorMessage", ex.getMessage());
            return "admin/dashboard";
        }
    }

    // ------------------------------------------------------------------ Βοηθητικό

    /**
     * Επιστρέφει το ID του συνδεδεμένου διαχειριστή.
     * Σύνδεσέ το με το δικό σας UserDetails ή μέθοδο εύρεσης ID από service.
     */
    private Long resolveCurrentAdminId(Principal principal) {
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            throw new ForbiddenException("Απαιτείται σύνδεση διαχειριστή.");
        }
        throw new ForbiddenException(
                "Συνδέστε το resolveCurrentAdminId με το ID του χρήστη '" + principal.getName() + "'."
        );
    }
}