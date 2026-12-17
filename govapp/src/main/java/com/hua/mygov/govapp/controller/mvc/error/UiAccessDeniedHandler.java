package com.hua.mygov.govapp.controller.mvc.error;

import com.hua.mygov.govapp.controller.mvc.Redirects;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.MissingCsrfTokenException;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.FlashMapManager;
import org.springframework.web.servlet.support.SessionFlashMapManager;

import java.io.IOException;

/**
 * AccessDeniedHandler του UI chain (Α2, Α4, Α5 της αναφοράς UX).
 *
 * <p>Ο CsrfFilter τρέχει πριν από τους controllers, άρα ένα πρόβλημα CSRF δεν φτάνει ποτέ στο
 * MvcExceptionControllerAdvice και ο χρήστης έβλεπε σκέτο 403. Εδώ ξεχωρίζουμε τρεις περιπτώσεις:</p>
 * <ol>
 *   <li><b>Πολύ μεγάλο αρχείο</b> (Α2): ο Tomcat σταματά να διαβάζει το multipart όταν ένα αρχείο
 *       ξεπερνά τα 5 MB (ή όλο το αίτημα τα 25 MB), οπότε δεν διαβάζεται ούτε το πεδίο {@code _csrf}.
 *       Το {@code request.getParts()} τότε πετά {@link IllegalStateException}. Επιστρέφουμε στη φόρμα
 *       με σαφές μήνυμα για το όριο.</li>
 *   <li><b>Έληξε η συνεδρία</b> (Α4): δεν υπάρχει token στη συνεδρία ({@link MissingCsrfTokenException}).
 *       Στέλνουμε στη σύνδεση με μήνυμα, αντί για 403.</li>
 *   <li><b>Παλιό token</b>: η συνεδρία ζει αλλά το token της φόρμας δεν ισχύει πια (π.χ. ο χρήστης
 *       συνδέθηκε ξανά σε άλλη καρτέλα). Επιστρέφουμε στη σελίδα με μήνυμα να ξαναστείλει τη φόρμα.</li>
 * </ol>
 * <p>Οτιδήποτε άλλο (π.χ. πολίτης ανοίγει σελίδα του admin) πηγαίνει στον προεπιλεγμένο χειρισμό: 403
 * και σελίδα error/403. Το redirect πηγαίνει πάντα σε path της ίδιας εφαρμογής ({@link Redirects}).</p>
 */
@Component
public class UiAccessDeniedHandler implements AccessDeniedHandler {

    static final String TOO_LARGE_MESSAGE = "Το αρχείο είναι πολύ μεγάλο και η φόρμα δεν στάλθηκε. "
            + "Το όριο είναι 5 MB ανά αρχείο και 25 MB συνολικά. Επιλέξτε μικρότερο αρχείο και ξαναστείλτε.";
    static final String STALE_FORM_MESSAGE = "Η φόρμα δεν ήταν πια έγκυρη (π.χ. συνδεθήκατε ξανά σε άλλη καρτέλα). "
            + "Δεν αποθηκεύτηκε τίποτα. Ξαναστείλτε τη.";
    static final String EXPIRED_LOGIN_PATH = "/login?expired";

    private final AccessDeniedHandler fallback = new AccessDeniedHandlerImpl();
    /** Ίδια αποθήκη με του DispatcherServlet (session), άρα το flash μήνυμα φαίνεται στην επόμενη σελίδα. */
    private final FlashMapManager flashMapManager = new SessionFlashMapManager();

    @Override
    public void handle(final HttpServletRequest request, final HttpServletResponse response,
                       final AccessDeniedException exception) throws IOException, ServletException {
        if (!(exception instanceof CsrfException) || response.isCommitted()) {
            this.fallback.handle(request, response, exception);
            return;
        }
        if (isOversizedMultipart(request)) {
            this.redirectBackWithError(request, response, TOO_LARGE_MESSAGE);
            return;
        }
        if (exception instanceof MissingCsrfTokenException || request.getSession(false) == null) {
            response.sendRedirect(request.getContextPath() + EXPIRED_LOGIN_PATH);
            return;
        }
        this.redirectBackWithError(request, response, STALE_FORM_MESSAGE);
    }

    /** true αν το αίτημα είναι multipart και ο Tomcat δεν μπόρεσε να το διαβάσει λόγω μεγέθους. */
    static boolean isOversizedMultipart(final HttpServletRequest request) {
        final String contentType = request.getContentType();
        if (contentType == null || !contentType.toLowerCase().startsWith("multipart/")) {
            return false;
        }
        try {
            request.getParts();
            return false;
        } catch (IllegalStateException e) {
            // Tomcat: FileSizeLimitExceeded / SizeLimitExceeded / FileCountLimitExceeded τυλιγμένα σε IllegalStateException
            return true;
        } catch (IOException | ServletException e) {
            return false;
        }
    }

    private void redirectBackWithError(final HttpServletRequest request, final HttpServletResponse response,
                                       final String message) throws IOException {
        final String target = Redirects.backPath(request, "/");
        final int q = target.indexOf('?');
        final String path = q < 0 ? target : target.substring(0, q);
        final FlashMap flash = new FlashMap();
        flash.put("errorMessage", message);
        flash.setTargetRequestPath(request.getContextPath() + path);
        this.flashMapManager.saveOutputFlashMap(flash, request, response);
        response.sendRedirect(request.getContextPath() + target);
    }
}
