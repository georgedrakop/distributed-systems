package com.hua.mygov.govapp.core.service.features.admin;

import com.hua.mygov.govapp.core.model.entity.*;
import com.hua.mygov.govapp.core.model.repository.*;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import org.springframework.stereotype.Component;

/**
 * Φορτώνει το τμήμα που επέλεξε ο Admin σε φόρμα (τύπος αιτήματος, λογαριασμός υπαλλήλου), στο πρότυπο του
 * {@link com.hua.mygov.govapp.core.service.features.common.ActorLoader}. Ήταν ιδιωτική μέθοδος του AdminService.
 */
@Component
public class DepartmentLoader {

    private final DepartmentRepository departmentRepository;

    public DepartmentLoader(DepartmentRepository departmentRepository) {
        this.departmentRepository = departmentRepository;
    }

    /** Τμήμα από τη φόρμα: null -> 400, ανύπαρκτο -> 404 (UC-14). */
    public Department department(Long departmentId) {
        if (departmentId == null) {
            throw new BusinessRuleException("Επιλέξτε τμήμα.");
        }
        return departmentRepository.findById(departmentId)
                .orElseThrow(() -> new NotFoundException("Το τμήμα δεν βρέθηκε.")); // UC-14
    }
}
