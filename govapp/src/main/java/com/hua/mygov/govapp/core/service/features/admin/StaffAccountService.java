package com.hua.mygov.govapp.core.service.features.admin;

import com.hua.mygov.govapp.core.model.entity.*;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import com.hua.mygov.govapp.core.model.repository.*;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.features.auth.helpers.RegistrationInputs;
import com.hua.mygov.govapp.core.service.features.common.ActorLoader;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.StaffAccountCommand;
import org.apache.commons.validator.routines.EmailValidator;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.*;

/**
 * ΠΑ-02 δημιουργία λογαριασμών προσωπικού (EMPLOYEE, ADMIN). Μόνο για ADMIN (T19, T20).
 */
@Service
public class StaffAccountService {

    private final UserRepository userRepository;
    private final DepartmentLoader departmentLoader;
    private final ActorLoader actors;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public StaffAccountService(UserRepository userRepository,
                               DepartmentLoader departmentLoader,
                               ActorLoader actors,
                               PasswordEncoder passwordEncoder,
                               Clock clock) {
        this.userRepository = userRepository;
        this.departmentLoader = departmentLoader;
        this.actors = actors;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ ΠΑ-02 λογαριασμοί προσωπικού

    @Transactional
    public User createStaffAccount(Long adminId, StaffAccountCommand cmd) {
        actors.requireRole(adminId, Role.ADMIN);
        if (cmd.role() == null || cmd.role() == Role.CITIZEN) {
            throw new BusinessRuleException("Ο ρόλος πρέπει να είναι EMPLOYEE ή ADMIN.");
        }
        String username = AdminInputs.required(cmd.username(), "Το όνομα χρήστη");
        if (username.contains("@")) {
            throw new BusinessRuleException("Το όνομα χρήστη δεν μπορεί να περιέχει '@'.");
        }
        String email = AdminInputs.required(cmd.email(), "Το email").toLowerCase(Locale.ROOT);
        if (!EmailValidator.getInstance().isValid(email)) {
            throw new BusinessRuleException("Μη έγκυρη μορφή email.");
        }
        if (cmd.password() == null || cmd.password().length() < RegistrationInputs.MIN_PASSWORD_LENGTH) {
            throw new BusinessRuleException("Ο κωδικός πρέπει να έχει τουλάχιστον "
                    + RegistrationInputs.MIN_PASSWORD_LENGTH + " χαρακτήρες.");
        }
        if (userRepository.existsByEmail(email) || userRepository.existsByUsername(username)) {
            throw new ConflictException("Το email ή το όνομα χρήστη χρησιμοποιείται ήδη.");
        }
        User u = new User();
        u.setUsername(username);
        u.setEmail(email);
        u.setPassword(passwordEncoder.encode(cmd.password()));
        u.setRole(cmd.role());
        u.setStatus(UserStatus.ACTIVE);
        u.setCreatedAt(clock.instant());
        if (cmd.role() == Role.EMPLOYEE) {
            u.setDepartment(departmentLoader.department(cmd.departmentId())); // ΠΑ-01: ο υπάλληλος ανήκει σε ένα τμήμα
        }
        try {
            return userRepository.saveAndFlush(u); // ταυτόχρονη δημιουργία: το UNIQUE κρίνει -> 409
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new ConflictException("Το email ή το όνομα χρήστη χρησιμοποιείται ήδη.", e);
        }
    }
}
