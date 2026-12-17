package com.hua.mygov.govapp.core.service;

import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import com.hua.mygov.govapp.core.model.repository.UserRepository;
import com.hua.mygov.govapp.core.service.exception.AuthenticationFailedException;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.RegisterCommand;
import com.hua.mygov.govapp.core.service.model.ServiceResults.EmailDelivery;
import com.hua.mygov.govapp.core.service.model.ServiceResults.RegistrationResult;
import com.hua.mygov.govapp.integration.exception.RemoteRejectedException;
import com.hua.mygov.govapp.integration.exception.RemoteUnavailableException;
import com.hua.mygov.govapp.integration.exception.RemoteUncertainException;
import com.hua.mygov.govapp.integration.ports.EmailVerificationPort;
import com.hua.mygov.govapp.integration.ports.emailSentPort;
import org.apache.commons.validator.routines.EmailValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

/**
 * UC-01 Εγγραφή και UC-02 Σύνδεση.
 * <p>
 * Σειρά βημάτων (D5): GET AbstractAPI -> TX-4 (INSERT user PENDING) -> commit -> POST Gmail.
 * Οι εξωτερικές κλήσεις γίνονται ΕΚΤΟΣ συναλλαγής (TransactionTemplate), ώστε ένα αργό Gmail να μην
 * κρατά σύνδεση της βάσης και ώστε το commit να μην εξαρτάται από το αν στάλθηκε το email.
 * Μετά από timeout του Gmail (D6a) ο λογαριασμός μένει PENDING και ο χρήστης ζητά επαναποστολή·
 * το POST ΔΕΝ επαναλαμβάνεται αυτόματα.
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    static final Duration CODE_TTL = Duration.ofMinutes(15);   // NFR-03
    static final int MAX_ATTEMPTS = 5;                         // NFR-03
    static final int MIN_PASSWORD_LENGTH = 8;

    private final UserRepository userRepository;
    private final EmailVerificationPort emailVerificationPort;
    private final emailSentPort emailSender;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public AuthService(UserRepository userRepository,
                       EmailVerificationPort emailVerificationPort,
                       emailSentPort emailSender,
                       PasswordEncoder passwordEncoder,
                       PlatformTransactionManager transactionManager,
                       Clock clock) {
        this.userRepository = userRepository;
        this.emailVerificationPort = emailVerificationPort;
        this.emailSender = emailSender;
        this.passwordEncoder = passwordEncoder;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    // ------------------------------------------------------------------ UC-01

    public RegistrationResult register(RegisterCommand cmd) {
        String email = normalizeEmail(cmd.email());
        String username = cmd.username() == null ? "" : cmd.username().trim();
        validateRegistration(username, email, cmd.password());

        var existing = userRepository.findByEmailIgnoreCase(email);
        if (existing.isPresent()) {
            if (existing.get().getStatus() == UserStatus.ACTIVE) {
                throw new ConflictException("Το email χρησιμοποιείται ήδη."); // T01
            }
            // D6a: νέα εγγραφή με email λογαριασμού PENDING λειτουργεί ως επαναποστολή, όχι 409
            return resendCode(email);
        }
        if (userRepository.existsByUsername(username)) {
            throw new ConflictException("Το όνομα χρήστη χρησιμοποιείται ήδη.");
        }

        // 1. GET παραδοσιμότητας ΠΡΙΝ από κάθε εγγραφή. RemoteUnavailableException -> 503 (D6b).
        if (!emailVerificationPort.isDeliverable(email)) {
            throw new BusinessRuleException("Το email δεν φαίνεται να υπάρχει ή δεν μπορεί να παραδοθεί."); // T02
        }

        // 2. TX-4: μόνο το INSERT
        int code = newCode();
        User saved;
        try {
            saved = tx.execute(status -> {
                User u = new User();
                u.setUsername(username);
                u.setEmail(email);
                u.setPassword(passwordEncoder.encode(cmd.password()));
                u.setRole(Role.CITIZEN);
                u.setStatus(UserStatus.PENDING);
                u.setCreatedAt(clock.instant());
                applyNewCode(u, code);
                return userRepository.saveAndFlush(u);
            });
        } catch (DataIntegrityViolationException e) {
            // Ταυτόχρονη εγγραφή με ίδιο email/username: το UNIQUE της βάσης κρίνει
            throw new ConflictException("Το email ή το όνομα χρήστη χρησιμοποιείται ήδη.", e);
        }

        // 3. POST Gmail ΜΕΤΑ το commit
        return sendCode(saved, code);
    }

    /** UC-01 επαναποστολή (D6a). Ο νέος κωδικός ακυρώνει τον παλιό. */
    public RegistrationResult resendCode(String rawEmail) {
        String email = normalizeEmail(rawEmail);
        int code = newCode();
        User user = tx.execute(status -> {
            User u = userRepository.findByEmailIgnoreCase(email)
                    .orElseThrow(() -> new NotFoundException("Δεν υπάρχει εκκρεμής εγγραφή για αυτό το email."));
            if (u.getStatus() == UserStatus.ACTIVE) {
                throw new ConflictException("Ο λογαριασμός είναι ήδη ενεργός.");
            }
            applyNewCode(u, code);
            return userRepository.save(u);
        });
        return sendCode(user, code);
    }

    /**
     * UC-01 επαλήθευση. noRollbackFor: ο μετρητής αποτυχημένων προσπαθειών πρέπει να αποθηκευτεί ΚΑΙ όταν
     * πετάμε BusinessRuleException, αλλιώς η απαγόρευση μετά από 5 προσπάθειες δεν θα ίσχυε ποτέ.
     */
    @Transactional(noRollbackFor = BusinessRuleException.class)
    public User verify(String rawEmail, String code) {
        String email = normalizeEmail(rawEmail);
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new BusinessRuleException("Λάθος ή ληγμένος κωδικός."));
        if (user.getStatus() == UserStatus.ACTIVE) {
            throw new ConflictException("Ο λογαριασμός είναι ήδη ενεργός.");
        }
        if (user.getVerificationCodeHash() == null
                || user.getVerificationExpiresAt() == null
                || clock.instant().isAfter(user.getVerificationExpiresAt())) {
            throw new BusinessRuleException("Ο κωδικός έληξε. Ζητήστε νέο κωδικό.");
        }
        if (user.getVerificationAttempts() >= MAX_ATTEMPTS) {
            throw new BusinessRuleException("Υπερβήκατε τις προσπάθειες. Ζητήστε νέο κωδικό.");
        }
        if (code == null || !passwordEncoder.matches(code.trim(), user.getVerificationCodeHash())) {
            user.setVerificationAttempts(user.getVerificationAttempts() + 1);
            userRepository.save(user);
            throw new BusinessRuleException("Λάθος κωδικός επαλήθευσης.");
        }
        user.setStatus(UserStatus.ACTIVE);
        user.setVerificationCodeHash(null);
        user.setVerificationExpiresAt(null);
        user.setVerificationAttempts(0);
        return userRepository.save(user);
    }

    // ------------------------------------------------------------------ UC-02

    /**
     * Έλεγχος στοιχείων για το POST /api/v1/auth/login (ο controller εκδίδει το JWT).
     * Για το Web UI το ίδιο κάνει η Spring Security μέσω UserDetailsService.
     * Ίδιο 401 για άγνωστο χρήστη, λάθος κωδικό ή μη ενεργό λογαριασμό (FR-02).
     */
    @Transactional(readOnly = true)
    public User authenticate(String usernameOrEmail, String password) {
        if (usernameOrEmail == null || password == null) {
            throw new AuthenticationFailedException();
        }
        String key = usernameOrEmail.trim();
        User user = userRepository.findByUsernameOrEmail(key, key.toLowerCase(Locale.ROOT))
                .orElseThrow(AuthenticationFailedException::new);
        if (!passwordEncoder.matches(password, user.getPassword()) || user.getStatus() != UserStatus.ACTIVE) {
            throw new AuthenticationFailedException();
        }
        return user;
    }

    // ------------------------------------------------------------------ βοηθητικά

    private RegistrationResult sendCode(User user, int code) {
        try {
            emailSender.sendEmail(user.getEmail(), code);
            return new RegistrationResult(user.getId(), user.getEmail(), EmailDelivery.SENT,
                    "Στάλθηκε κωδικός επαλήθευσης στο email σας.");
        } catch (RemoteUncertainException e) {
            // D6a: το email ΜΠΟΡΕΙ να έχει σταλεί. Δεν το ξαναστέλνουμε αυτόματα.
            log.warn("Αβέβαιη αποστολή κωδικού για user {}", user.getId());
            return new RegistrationResult(user.getId(), user.getEmail(), EmailDelivery.UNCERTAIN,
                    "Η αποστολή δεν επιβεβαιώθηκε. Ελέγξτε τα εισερχόμενα ή ζητήστε νέο κωδικό.");
        } catch (RemoteUnavailableException | RemoteRejectedException e) {
            log.warn("Αποτυχία αποστολής κωδικού για user {}: {}", user.getId(), e.getMessage());
            return new RegistrationResult(user.getId(), user.getEmail(), EmailDelivery.NOT_SENT,
                    "Ο λογαριασμός δημιουργήθηκε, αλλά το email δεν στάλθηκε. Ζητήστε νέο κωδικό σε λίγο.");
        } catch (IllegalArgumentException e) {
            // Ο έλεγχος της emailSentPort (μορφή/παραδοσιμότητα) απέρριψε τη διεύθυνση
            throw new BusinessRuleException(e.getMessage());
        }
    }

    private void applyNewCode(User u, int code) {
        u.setVerificationCodeHash(passwordEncoder.encode(String.valueOf(code)));
        u.setVerificationExpiresAt(Instant.now(clock).plus(CODE_TTL));
        u.setVerificationAttempts(0);
    }

    private int newCode() {
        return 100_000 + random.nextInt(900_000); // 6ψήφιος
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static void validateRegistration(String username, String email, String password) {
        // Χωρίς '@', ώστε η σύνδεση "username ή email" να βρίσκει πάντα το πολύ έναν χρήστη
        if (username.isBlank() || username.length() > 50 || username.contains("@")) {
            throw new BusinessRuleException("Μη έγκυρο όνομα χρήστη.");
        }
        if (!EmailValidator.getInstance().isValid(email)) {
            throw new BusinessRuleException("Μη έγκυρη μορφή email.");
        }
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new BusinessRuleException("Ο κωδικός πρέπει να έχει τουλάχιστον " + MIN_PASSWORD_LENGTH + " χαρακτήρες.");
        }
    }
}
