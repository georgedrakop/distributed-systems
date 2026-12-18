package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.model.enums.EmailDeliveryStatus;
import com.hua.mygov.govapp.core.security.CurrentUserProvider;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.features.auth.AuthService;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.RegisterCommand;
import com.hua.mygov.govapp.core.service.model.ServiceResults.RegistrationResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * MVC Controller για σύνδεση, εγγραφή και επιβεβαίωση email (UC-01).
 * Το POST /login το χειρίζεται το Spring Security (formLogin στο SecurityConfig).
 * Δεν καλεί απευθείας Repository· όλη η λογική είναι στο AuthService.
 */
@Controller
public class AuthMvcController {

    private final AuthService authService;
    private final CurrentUserProvider currentUserProvider;

    public AuthMvcController(final AuthService authService, final CurrentUserProvider currentUserProvider) {
        if (authService == null) throw new NullPointerException();
        if (currentUserProvider == null) throw new NullPointerException();
        this.authService = authService;
        this.currentUserProvider = currentUserProvider;
    }

    /** Φόρμα εγγραφής (form-backing object) με Bean Validation. */
    public record RegisterForm(
            @NotBlank(message = "Το όνομα χρήστη είναι υποχρεωτικό")
            @Size(max = 50, message = "Έως 50 χαρακτήρες") String username,
            @NotBlank(message = "Το email είναι υποχρεωτικό")
            @Email(message = "Γράψτε το email στη μορφή onoma@example.gr") String email,
            @NotBlank(message = "Ο κωδικός είναι υποχρεωτικός")
            @Size(min = 8, max = 72, message = "Ο κωδικός πρέπει να έχει 8 έως 72 χαρακτήρες") String password
    ) {}

    // ------------------------------------------------------------------ Σύνδεση

    @GetMapping("/login")
    public String loginPage(@RequestParam(required = false) final String error,
                            @RequestParam(required = false) final String logout,
                            @RequestParam(required = false) final String expired,
                            final Model model) {
        if (this.currentUserProvider.getCurrentUser().isPresent()) {
            return "redirect:/";
        }
        model.addAttribute("pageTitle", "Σύνδεση");
        if (error != null) {
            model.addAttribute("errorMessage",
                    "Το όνομα χρήστη ή ο κωδικός δεν είναι σωστά. Αν μόλις κάνατε εγγραφή, επιβεβαιώστε πρώτα το email σας.");
        }
        if (logout != null) {
            model.addAttribute("infoMessage", "Αποσυνδεθήκατε.");
        }
        if (expired != null) {
            // UiAccessDeniedHandler: η φόρμα στάλθηκε αφού είχε λήξει η συνεδρία
            model.addAttribute("infoMessage", "Η σύνδεσή σας έληξε και η φόρμα δεν στάλθηκε. Συνδεθείτε ξανά.");
        }
        return "auth/login";
    }

    // ------------------------------------------------------------------ Εγγραφή

    @GetMapping("/register")
    public String registerForm(final Model model) {
        if (this.currentUserProvider.getCurrentUser().isPresent()) {
            return "redirect:/";
        }
        model.addAttribute("pageTitle", "Δημιουργία λογαριασμού");
        model.addAttribute("registerForm", new RegisterForm("", "", ""));
        return "auth/register";
    }

    @PostMapping("/register")
    public String registerSubmit(@Valid @ModelAttribute("registerForm") final RegisterForm form,
                                 final BindingResult bindingResult,
                                 final RedirectAttributes redirect,
                                 final Model model) {
        model.addAttribute("pageTitle", "Δημιουργία λογαριασμού");
        if (bindingResult.hasErrors()) {
            model.addAttribute("errorMessage", "Ελέγξτε τα πεδία της φόρμας.");
            return "auth/register";
        }
        try {
            final RegistrationResult result = this.authService.register(
                    new RegisterCommand(form.username(), form.email(), form.password()));
            addDeliveryMessage(result, redirect);
            // Επόμενο βήμα: ο πολίτης γράφει τον κωδικό που του στείλαμε
            redirect.addAttribute("email", result.email());
            return "redirect:/verify";
        } catch (ConflictException | BusinessRuleException e) {
            // Διπλότυπο username/email ή παραβίαση κανόνα: μένουμε στη φόρμα με τα στοιχεία που έγραψε
            model.addAttribute("errorMessage", e.getMessage());
            return "auth/register";
        }
    }

    // ------------------------------------------------------------------ Επιβεβαίωση email

    /**
     * Η σελίδα δείχνει την κατάσταση της ασύγχρονης αποστολής (QUEUED, SENT, UNCERTAIN, NOT_SENT). Όσο είναι
     * QUEUED, η σελίδα ανανεώνεται μόνη της μέχρι να απαντήσει το Gmail.
     */
    @GetMapping("/verify")
    public String verifyForm(@RequestParam(required = false) final String email, final Model model) {
        model.addAttribute("pageTitle", "Επιβεβαίωση email");
        if (email != null && !email.isBlank()) {
            this.authService.deliveryStatus(email)
                    .ifPresent(status -> model.addAttribute("delivery", status.name()));
        }
        return "auth/verify";
    }

    @PostMapping("/verify")
    public String verifySubmit(@RequestParam(required = false) final String email,
                               @RequestParam(required = false) final String code,
                               final RedirectAttributes redirect) {
        if (email == null || email.isBlank() || code == null || !code.trim().matches("\\d{6}")) {
            redirect.addFlashAttribute("errorMessage", "Γράψτε το email σας και τον εξαψήφιο κωδικό.");
            redirect.addAttribute("email", email);
            return "redirect:/verify";
        }
        try {
            this.authService.verify(email, code.trim());
            redirect.addFlashAttribute("successMessage",
                    "Το email επιβεβαιώθηκε. Συνδεθείτε με το όνομα χρήστη και τον κωδικό σας.");
            return "redirect:/login";
        } catch (ConflictException e) {
            // Ο λογαριασμός είναι ήδη ενεργός
            redirect.addFlashAttribute("infoMessage", e.getMessage());
            return "redirect:/login";
        } catch (BusinessRuleException | NotFoundException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
            redirect.addAttribute("email", email);
            return "redirect:/verify";
        }
    }

    @PostMapping("/verify/resend")
    public String resendCode(@RequestParam(required = false) final String email,
                             final RedirectAttributes redirect) {
        redirect.addAttribute("email", email);
        if (email == null || email.isBlank()) {
            redirect.addFlashAttribute("errorMessage", "Γράψτε το email σας και πατήστε ξανά «Αποστολή νέου κωδικού».");
            return "redirect:/verify";
        }
        try {
            addDeliveryMessage(this.authService.resendCode(email), redirect);
        } catch (ConflictException | BusinessRuleException | NotFoundException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/verify";
    }

    /** Η αποστολή γίνεται στο παρασκήνιο· το τελικό αποτέλεσμα το δείχνει η σελίδα /verify. */
    private static void addDeliveryMessage(final RegistrationResult result, final RedirectAttributes redirect) {
        if (result.delivery() == EmailDeliveryStatus.QUEUED) {
            redirect.addFlashAttribute("successMessage",
                    "Στέλνουμε κωδικό επιβεβαίωσης στο " + result.email() + ". Θα φτάσει σε λίγα δευτερόλεπτα.");
        }
    }
}
