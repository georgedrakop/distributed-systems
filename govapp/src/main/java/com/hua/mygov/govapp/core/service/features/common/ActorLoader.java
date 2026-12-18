package com.hua.mygov.govapp.core.service.features.common;

import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import com.hua.mygov.govapp.core.model.repository.UserRepository;
import com.hua.mygov.govapp.core.service.exception.ForbiddenException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import org.springframework.stereotype.Component;

/**
 * Φορτώνει τον χρήστη που κάνει την ενέργεια και ελέγχει τον ρόλο του στον server (NFR-02).
 * Οι controllers περνούν το id του συνδεδεμένου χρήστη (από session ή JWT), όχι κάτι που έστειλε ο client.
 * Ο έλεγχος γίνεται εδώ επιπλέον του Spring Security, ώστε να ισχύει για MVC και REST.
 */
@Component
public class ActorLoader {

    private final UserRepository userRepository;

    public ActorLoader(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public User require(Long userId) {
        if (userId == null) {
            throw new ForbiddenException("Απαιτείται σύνδεση.");
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Ο χρήστης δεν βρέθηκε."));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ForbiddenException("Ο λογαριασμός δεν είναι ενεργός.");
        }
        return user;
    }

    public User requireRole(Long userId, Role role) {
        User user = require(userId);
        if (user.getRole() != role) {
            throw new ForbiddenException("Η ενέργεια δεν επιτρέπεται για τον ρόλο σας.");
        }
        return user;
    }

    /** Υπάλληλος με τμήμα (ΠΑ-01). */
    public User requireEmployee(Long userId) {
        User user = requireRole(userId, Role.EMPLOYEE);
        if (user.getDepartment() == null) {
            throw new ForbiddenException("Ο υπάλληλος δεν έχει αντιστοιχιστεί σε τμήμα.");
        }
        return user;
    }

    /** BR αρμοδιότητας: ο υπάλληλος ενεργεί μόνο στο τμήμα του -> 403. */
    public void requireSameDepartment(User employee, Long departmentId, String what) {
        if (departmentId == null || !departmentId.equals(employee.getDepartment().getId())) {
            throw new ForbiddenException(what + " ανήκει σε άλλο τμήμα.");
        }
    }
}
