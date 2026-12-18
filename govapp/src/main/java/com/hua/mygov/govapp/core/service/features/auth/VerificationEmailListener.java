package com.hua.mygov.govapp.core.service.features.auth;

import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.EmailDeliveryStatus;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import com.hua.mygov.govapp.core.model.repository.UserRepository;
import com.hua.mygov.govapp.core.service.model.VerificationCodeIssued;
import com.hua.mygov.govapp.integration.exception.RemoteRejectedException;
import com.hua.mygov.govapp.integration.exception.RemoteUnavailableException;
import com.hua.mygov.govapp.integration.exception.RemoteUncertainException;
import com.hua.mygov.govapp.integration.ports.emailSentPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;

/**
 * Ασύγχρονη αποστολή του κωδικού επαλήθευσης (UC-01, D5/D6a).
 * <ul>
 *   <li>{@code AFTER_COMMIT}: στέλνουμε μόνο αν ο λογαριασμός/κωδικός αποθηκεύτηκε. Σε rollback δεν φεύγει email.</li>
 *   <li>{@code @Async("externalCallsExecutor")}: το POST στο Gmail τρέχει σε δικό του thread, οπότε η απάντηση
 *       της εγγραφής δεν περιμένει το εξωτερικό API.</li>
 *   <li>Το POST δεν επαναλαμβάνεται αυτόματα (δεν είναι idempotent). Το αποτέλεσμα γράφεται στον χρήστη
 *       ({@code email_delivery}): SENT, UNCERTAIN (χαμένη απάντηση) ή NOT_SENT, και φαίνεται στη σελίδα /verify.</li>
 *   <li>Αν στο μεταξύ εκδόθηκε νεότερος κωδικός (επαναποστολή) ή ο λογαριασμός ενεργοποιήθηκε, η αποστολή
 *       παραλείπεται, ώστε να μη φτάσει παλιός κωδικός μετά από νεότερο.</li>
 * </ul>
 * Ξεχωριστό bean από το AuthService, γιατί το {@code @Async} δεν εφαρμόζεται σε κλήση μέσα στην ίδια κλάση.
 */
@Component
public class VerificationEmailListener {

    private static final Logger log = LoggerFactory.getLogger(VerificationEmailListener.class);

    private final emailSentPort emailSender;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate tx;
    private final Clock clock;

    public VerificationEmailListener(emailSentPort emailSender,
                                     UserRepository userRepository,
                                     PasswordEncoder passwordEncoder,
                                     PlatformTransactionManager transactionManager,
                                     Clock clock) {
        this.emailSender = emailSender;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    @Async("externalCallsExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCodeIssued(VerificationCodeIssued event) {
        deliver(event);
    }

    /**
     * Στέλνει τον κωδικό και καταγράφει το αποτέλεσμα. Επιστρέφει null αν η αποστολή παραλείφθηκε.
     * Δημόσια για τα tests (καλείται συγχρονικά, χωρίς executor).
     */
    public EmailDeliveryStatus deliver(VerificationCodeIssued event) {
        if (!isCurrent(event)) {
            log.info("Παράλειψη αποστολής για user {}: νεότερος κωδικός ή ενεργός λογαριασμός", event.userId());
            return null;
        }
        EmailDeliveryStatus result;
        try {
            emailSender.sendEmail(event.email(), event.code());
            result = EmailDeliveryStatus.SENT;
        } catch (RemoteUncertainException e) {
            // D6a: timeout μετά την αποστολή του POST. Το email ΜΠΟΡΕΙ να στάλθηκε· δεν το ξαναστέλνουμε.
            log.warn("Αβέβαιη αποστολή κωδικού για user {}", event.userId());
            result = EmailDeliveryStatus.UNCERTAIN;
        } catch (RemoteUnavailableException | RemoteRejectedException | IllegalArgumentException e) {
            log.warn("Αποτυχία αποστολής κωδικού για user {}: {}", event.userId(), e.getMessage());
            result = EmailDeliveryStatus.NOT_SENT;
        } catch (RuntimeException e) {
            // Σε thread του executor κανείς δεν θα δει την εξαίρεση· την καταγράφουμε ως αποτυχία
            log.error("Απρόσμενο σφάλμα στην αποστολή κωδικού για user {}", event.userId(), e);
            result = EmailDeliveryStatus.NOT_SENT;
        }
        record(event, result);
        return result;
    }

    /** Ο κωδικός του event είναι ακόμα ο ισχύων και ο λογαριασμός περιμένει επαλήθευση; */
    private boolean isCurrent(VerificationCodeIssued event) {
        Boolean current = tx.execute(status -> userRepository.findById(event.userId())
                .map(u -> matches(u, event))
                .orElse(false));
        return Boolean.TRUE.equals(current);
    }

    /** Γράφει το αποτέλεσμα, μόνο αν στο μεταξύ δεν εκδόθηκε νεότερος κωδικός (lock στη γραμμή του χρήστη). */
    private void record(VerificationCodeIssued event, EmailDeliveryStatus result) {
        tx.executeWithoutResult(status -> userRepository.findByEmailForUpdate(event.email())
                .filter(u -> u.getId().equals(event.userId()) && matches(u, event))
                .ifPresent(u -> {
                    u.setEmailDelivery(result);
                    u.setEmailDeliveryAt(clock.instant());
                    userRepository.save(u);
                }));
    }

    private boolean matches(User u, VerificationCodeIssued event) {
        return u.getStatus() == UserStatus.PENDING
                && u.getVerificationCodeHash() != null
                && passwordEncoder.matches(String.valueOf(event.code()), u.getVerificationCodeHash());
    }
}
