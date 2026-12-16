package com.hua.mygov.govapp.controller.mvc.error;

import com.hua.mygov.govapp.controller.mvc.Redirects;
import com.hua.mygov.govapp.core.service.exception.AuthenticationFailedException;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.ForbiddenException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.integration.exception.RemoteContractException;
import com.hua.mygov.govapp.integration.exception.RemoteRejectedException;
import com.hua.mygov.govapp.integration.exception.RemoteUnavailableException;
import com.hua.mygov.govapp.integration.exception.RemoteUncertainException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Χειρισμός σφαλμάτων για τους MVC controllers (σελίδες Thymeleaf), το αντίστοιχο του
 * ServiceExceptionRestControllerAdvice για το REST API.
 *
 * - Σε POST (υποβολή φόρμας): flash errorMessage και redirect πίσω στη σελίδα της φόρμας (Post/Redirect/Get).
 * - Σε GET (προβολή σελίδας): σελίδα σφάλματος error/403, error/404 ή error/503 με το σωστό HTTP status.
 *
 * Δεν πιάνει το AccessDeniedException του @PreAuthorize: αυτό το χειρίζεται το Spring Security
 * (redirect στο /login για ανώνυμους, 403 για συνδεδεμένους με λάθος ρόλο).
 */
@ControllerAdvice(basePackages = "com.hua.mygov.govapp.controller.mvc")
@Order(0)
public class MvcExceptionControllerAdvice {

    private static final Logger LOGGER = LoggerFactory.getLogger(MvcExceptionControllerAdvice.class);

    private static final String LOCKED_MESSAGE =
            "Το στοιχείο το επεξεργάζεται άλλος χρήστης αυτή τη στιγμή. Τίποτα δεν άλλαξε. Δοκιμάστε ξανά.";

    private static final String REMOTE_MESSAGE =
            "Μια εξωτερική υπηρεσία δεν απαντά αυτή τη στιγμή. Τίποτα δεν αποθηκεύτηκε. Δοκιμάστε ξανά σε λίγα λεπτά.";

    @ExceptionHandler({BusinessRuleException.class, AuthenticationFailedException.class})
    public String businessRule(final RuntimeException e, final HttpServletRequest request,
                               final HttpServletResponse response, final Model model,
                               final RedirectAttributes redirect) {
        return respond(request, response, model, redirect, HttpServletResponse.SC_BAD_REQUEST,
                "error/error", e.getMessage());
    }

    @ExceptionHandler(ConflictException.class)
    public String conflict(final ConflictException e, final HttpServletRequest request,
                           final HttpServletResponse response, final Model model,
                           final RedirectAttributes redirect) {
        return respond(request, response, model, redirect, HttpServletResponse.SC_CONFLICT,
                "error/error", e.getMessage());
    }

    /**
     * lock_timeout (3 s) της PostgreSQL: άλλη συναλλαγή κρατά το ίδιο αίτημα/ραντεβού. Αντί να περιμένει
     * χωρίς όριο, ο χρήστης βλέπει 409 και ξαναδοκιμάζει. Τίποτα δεν έχει αλλάξει (rollback).
     */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    public String locked(final PessimisticLockingFailureException e, final HttpServletRequest request,
                         final HttpServletResponse response, final Model model,
                         final RedirectAttributes redirect) {
        LOGGER.info("Lock timeout στο {}: {}", request.getRequestURI(), e.getMessage());
        return respond(request, response, model, redirect, HttpServletResponse.SC_CONFLICT,
                "error/error", LOCKED_MESSAGE);
    }

    @ExceptionHandler(NotFoundException.class)
    public String notFound(final NotFoundException e, final HttpServletRequest request,
                           final HttpServletResponse response, final Model model,
                           final RedirectAttributes redirect) {
        return respond(request, response, model, redirect, HttpServletResponse.SC_NOT_FOUND,
                "error/404", e.getMessage());
    }

    @ExceptionHandler({ForbiddenException.class, SecurityException.class})
    public String forbidden(final RuntimeException e, final HttpServletRequest request,
                            final HttpServletResponse response, final Model model,
                            final RedirectAttributes redirect) {
        // Το SecurityException του CurrentUserProvider έχει αγγλικό τεχνικό μήνυμα: δεν το δείχνουμε
        final String message = e instanceof ForbiddenException ? e.getMessage() : null;
        return respond(request, response, model, redirect, HttpServletResponse.SC_FORBIDDEN,
                "error/403", message);
    }

    @ExceptionHandler({RemoteUnavailableException.class, RemoteContractException.class,
            RemoteRejectedException.class, RemoteUncertainException.class})
    public String remote(final RuntimeException e, final HttpServletRequest request,
                         final HttpServletResponse response, final Model model,
                         final RedirectAttributes redirect) {
        LOGGER.warn("Εξωτερική υπηρεσία μη διαθέσιμη: {}", e.getMessage());
        return respond(request, response, model, redirect, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                "error/503", REMOTE_MESSAGE);
    }

    private static String respond(final HttpServletRequest request, final HttpServletResponse response,
                                  final Model model, final RedirectAttributes redirect,
                                  final int status, final String errorView, final String message) {
        if ("POST".equalsIgnoreCase(request.getMethod())) {
            redirect.addFlashAttribute("errorMessage",
                    message != null ? message : "Η ενέργεια δεν επιτρέπεται.");
            return Redirects.back(request, "/");
        }
        response.setStatus(status);
        model.addAttribute("reason", message);
        return errorView;
    }
}
