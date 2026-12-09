package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.security.CurrentUserProvider;
import com.hua.mygov.govapp.core.service.AdminService;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ApplicationTypeCommand;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.StaffAccountCommand;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
 * MVC Controller διαχείρισης: στατιστικά, υπηρεσίες, τμήματα, λογαριασμοί προσωπικού.
 * Μία σελίδα (admin/dashboard) με ενότητες. Μόνο για ROLE_ADMIN (@PreAuthorize σε όλη την κλάση).
 */
@Controller
@RequestMapping("/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminMvcController {

    private final AdminService adminService;
    private final CurrentUserProvider currentUserProvider;

    public AdminMvcController(final AdminService adminService, final CurrentUserProvider currentUserProvider) {
        if (adminService == null) throw new NullPointerException();
        if (currentUserProvider == null) throw new NullPointerException();
        this.adminService = adminService;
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
            Long departmentId // υποχρεωτικό όταν role == EMPLOYEE (ελέγχεται στο AdminService)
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
        final Department created = this.adminService.createDepartment(adminId, name, description);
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
            this.adminService.createApplicationType(adminId, new ApplicationTypeCommand(
                    form.name(), form.description(), form.departmentId(), form.mitosId(), form.deadlineDays()));
            redirect.addFlashAttribute("successMessage", "Η υπηρεσία «" + form.name() + "» δημιουργήθηκε.");
            return "redirect:/admin#types";
        } catch (ConflictException | BusinessRuleException | NotFoundException e) {
            model.addAttribute("errorMessage", e.getMessage());
            this.populateDashboard(model);
            return "admin/dashboard";
        }
    }

    @PostMapping("/types/{id}/active")
    public String toggleTypeActive(@PathVariable final Long id,
                                   @RequestParam final boolean active,
                                   final RedirectAttributes redirect) {
        final long adminId = this.currentUserProvider.requiredAdminId();
        this.adminService.setActive(adminId, id, active);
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
            final User created = this.adminService.createStaffAccount(adminId, new StaffAccountCommand(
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

    /** Γεμίζει όλη τη σελίδα. Καλείται και όταν ξαναδείχνουμε μια φόρμα μετά από σφάλμα, ώστε να μη χάνονται δεδομένα. */
    private void populateDashboard(final Model model) {
        final long adminId = this.currentUserProvider.requiredAdminId();
        model.addAttribute("pageTitle", "Διαχείριση");
        model.addAttribute("stats", this.adminService.statistics(adminId));
        model.addAttribute("departments", this.adminService.listDepartments());
        model.addAttribute("types", this.adminService.listAllTypes(adminId));
        if (!model.containsAttribute("typeForm")) {
            model.addAttribute("typeForm", new CreateTypeForm("", "", null, "", 30));
        }
        if (!model.containsAttribute("staffForm")) {
            model.addAttribute("staffForm", new CreateStaffForm("", "", "", Role.EMPLOYEE, null));
        }
    }
}
