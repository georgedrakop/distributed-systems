package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.service.AuthService;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.RegisterCommand;
import com.hua.mygov.govapp.core.service.model.ServiceResults.RegistrationResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * MVC Controller για την αυθεντικοποίηση και εγγραφή χρηστών (σελίδες Thymeleaf).
 * Δεν καλεί απευθείας Repository· αναθέτει όλη την επιχειρησιακή λογική στο AuthService.
 */
@Controller
@RequiredArgsConstructor
public class AuthMvcController {

    // Το service που εκτελεί την επιχειρησιακή λογική εγγραφής και επαλήθευσης
    private final AuthService authService;

    // Constructor injection του AuthService
    public AuthMvcController(AuthService authService) {
        this.authService = authService;
    }

    /**
     * Αντικείμενο φόρμας (form-backing object) για την εγγραφή χρήστη,
     * με κανόνες validation (Bean Validation / Jakarta Validation).
     */
    public record RegisterForm(
            @NotBlank(message = "Το όνομα χρήστη είναι υποχρεωτικό")
            @Size(max = 50, message = "Έως 50 χαρακτήρες") String username,

            @NotBlank(message = "Το email είναι υποχρεωτικό")
            @Email(message = "Μη έγκυρη μορφή email") String email,

            @NotBlank(message = "Ο κωδικός είναι υποχρεωτικός")
            @Size(min = 8, message = "Ο κωδικός πρέπει να έχει τουλάχιστον 8 χαρακτήρες") String password
    ) {}

    /**
     * Εμφανίζει τη σελίδα σύνδεσης (/login) και προαιρετικά μηνύματα
     * όταν υπάρχει σφάλμα σύνδεσης (?error) ή αποσύνδεση (?logout).
     */
    @GetMapping("/login")
    public String loginPage(
            @RequestParam(required = false) String error,
            @RequestParam(required = false) String logout,
            Model model
    ) {
        model.addAttribute("pageTitle", "Σύνδεση");

        if (error != null) {
            model.addAttribute("errorMessage", "Λάθος στοιχεία σύνδεσης. Προσπαθήστε ξανά.");
        }
        if (logout != null) {
            model.addAttribute("infoMessage", "Αποσυνδεθήκατε με επιτυχία.");
        }

        // Επιστρέφει το Thymeleaf template src/main/resources/templates/auth/login.html
        return "auth/login";
    }

    /**
     * Εμφανίζει τη φόρμα εγγραφής (/register) με ένα αρχικό κενό RegisterForm.
     */
    @GetMapping("/register")
    public String registerForm(Model model) {
        model.addAttribute("pageTitle", "Εγγραφή");
        model.addAttribute("registerForm", new RegisterForm("", "", ""));

        // Επιστρέφει το Thymeleaf template src/main/resources/templates/auth/register.html
        return "auth/register";
    }

    /**
     * Δέχεται την υποβολή της φόρμας εγγραφής (POST /register),
     * ελέγχει τα πεδία και καλεί το AuthService για τη δημιουργία λογαριασμού.
     */
    @PostMapping("/register")
    public String registerSubmit(
            @Valid @ModelAttribute("registerForm") RegisterForm form, // Δένει τα πεδία της φόρμας και τρέχει validation
            BindingResult bindingResult,                              // Κρατάει τα σφάλματα validation
            RedirectAttributes redirectAttributes,                      // Περνάει flash μηνύματα μετά από redirect
            Model model                                                 // Περνάει δεδομένα όταν επιστρέφουμε στο ίδιο view
    ) {
        // 1. Αν υπάρχουν σφάλματα στα πεδία της φόρμας, μένουμε στη σελίδα εγγραφής
        if (bindingResult.hasErrors()) {
            model.addAttribute("pageTitle", "Εγγραφή");
            model.addAttribute("errorMessage", "Ελέγξτε τα πεδία της φόρμας.");
            return "auth/register";
        }

        try {
            // 2. Μετατρέπουμε τη φόρμα σε RegisterCommand και καλούμε το service
            RegistrationResult result = authService.register(
                    new RegisterCommand(form.username(), form.email(), form.password())
            );

            // 3. Σε επιτυχία, περνάμε μήνυμα μέσω redirect (Post/Redirect/Get pattern)
            redirectAttributes.addFlashAttribute("successMessage", result.message());
            return "redirect:/login";
        } catch (ConflictException | BusinessRuleException ex) {
            // 4. Αν παραβιαστεί επιχειρησιακός κανόνας ή υπάρχει διπλότυπο email/username,
            // εμφανίζουμε το μήνυμα σφάλματος ξανά στη φόρμα εγγραφής
            model.addAttribute("pageTitle", "Εγγραφή");
            model.addAttribute("errorMessage", ex.getMessage());
            return "auth/register";
        }
    }
}