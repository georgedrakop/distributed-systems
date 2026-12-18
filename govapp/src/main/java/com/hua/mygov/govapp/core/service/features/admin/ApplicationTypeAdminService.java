package com.hua.mygov.govapp.core.service.features.admin;

import com.hua.mygov.govapp.core.model.entity.*;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.repository.*;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.features.catalog.CatalogService;
import com.hua.mygov.govapp.core.service.features.common.ActorLoader;
import com.hua.mygov.govapp.core.service.features.common.helpers.Texts;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ApplicationTypeCommand;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * UC-13 τύποι αιτημάτων και UC-14 αντιστοίχιση σε τμήματα. Μόνο για ADMIN (T19, T20).
 * Τα δικαιολογητικά κάθε τύπου είναι στο {@link DocumentRequirementAdminService}.
 */
@Service
public class ApplicationTypeAdminService {

    private final ApplicationTypeRepository typeRepository;
    private final CatalogService catalogService;
    private final DepartmentLoader departmentLoader;
    private final ActorLoader actors;

    public ApplicationTypeAdminService(ApplicationTypeRepository typeRepository,
                                       CatalogService catalogService,
                                       DepartmentLoader departmentLoader,
                                       ActorLoader actors) {
        this.typeRepository = typeRepository;
        this.catalogService = catalogService;
        this.departmentLoader = departmentLoader;
        this.actors = actors;
    }

    // ------------------------------------------------------------------ UC-13 / UC-14 τύποι αιτημάτων

    /**
     * Δημιουργία τύπου. Διπλό όνομα -> 409, ανύπαρκτο τμήμα -> 404. Αν δοθεί κωδικός MITOS, επιβεβαιώνεται
     * με GET πριν αποθηκευτεί (εκτός συναλλαγής, άρα η μέθοδος δεν είναι @Transactional).
     */
    public ApplicationType createApplicationType(Long adminId, ApplicationTypeCommand cmd) {
        actors.requireRole(adminId, Role.ADMIN);
        String name = AdminInputs.required(cmd.name(), "Το όνομα τύπου");
        if (typeRepository.existsByName(name)) {
            throw new ConflictException("Υπάρχει ήδη τύπος αιτήματος με αυτό το όνομα.");
        }
        Department department = departmentLoader.department(cmd.departmentId());
        String mitosId = checkedMitosId(cmd.mitosId());

        ApplicationType type = new ApplicationType();
        type.setName(name);
        type.setDescription(Texts.trimToNull(cmd.description()));
        type.setDepartment(department);
        type.setMitosId(mitosId);
        type.setDeadlineDays(deadline(cmd.deadlineDays(), 30));
        type.setActive(true);
        return saveType(type);
    }

    public ApplicationType updateApplicationType(Long adminId, Long typeId, ApplicationTypeCommand cmd) {
        actors.requireRole(adminId, Role.ADMIN);
        ApplicationType type = type(typeId);
        if (cmd.name() != null) {
            String name = AdminInputs.required(cmd.name(), "Το όνομα τύπου");
            if (typeRepository.existsByNameAndIdNot(name, typeId)) {
                throw new ConflictException("Υπάρχει ήδη τύπος αιτήματος με αυτό το όνομα.");
            }
            type.setName(name);
        }
        if (cmd.description() != null) {
            type.setDescription(Texts.trimToNull(cmd.description()));
        }
        if (cmd.departmentId() != null) {
            type.setDepartment(departmentLoader.department(cmd.departmentId()));
        }
        if (cmd.mitosId() != null && !Objects.equals(Texts.trimToNull(cmd.mitosId()), type.getMitosId())) {
            // GET στο MITOS μόνο όταν αλλάζει ο κωδικός· κενό = αφαίρεση
            type.setMitosId(checkedMitosId(cmd.mitosId()));
        }
        if (cmd.deadlineDays() != null) {
            type.setDeadlineDays(deadline(cmd.deadlineDays(), type.getDeadlineDays()));
        }
        return saveType(type);
    }

    /** UC-14: αντιστοίχιση τύπου σε τμήμα. Ανύπαρκτο τμήμα -> 404. */
    @Transactional
    public ApplicationType assignDepartment(Long adminId, Long typeId, Long departmentId) {
        actors.requireRole(adminId, Role.ADMIN);
        ApplicationType type = type(typeId);
        type.setDepartment(departmentLoader.department(departmentId));
        return typeRepository.save(type);
    }

    /** UC-13: απενεργοποίηση αντί διαγραφής (τα υπάρχοντα αιτήματα κρατούν τον τύπο τους). */
    @Transactional
    public ApplicationType setActive(Long adminId, Long typeId, boolean active) {
        actors.requireRole(adminId, Role.ADMIN);
        ApplicationType type = type(typeId);
        type.setActive(active);
        return typeRepository.save(type);
    }

    @Transactional(readOnly = true)
    public List<ApplicationType> listAllTypes(Long adminId) {
        actors.requireRole(adminId, Role.ADMIN);
        return typeRepository.findAll();
    }

    /** Τύπος για τη σελίδα επεξεργασίας (UC-13), και ανενεργός. */
    @Transactional(readOnly = true)
    public ApplicationType getType(Long adminId, Long typeId) {
        actors.requireRole(adminId, Role.ADMIN);
        return type(typeId);
    }

    // ------------------------------------------------------------------ βοηθητικά

    private ApplicationType saveType(ApplicationType type) {
        try {
            return typeRepository.save(type);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            // ταυτόχρονη δημιουργία ίδιου ονόματος: το UNIQUE της βάσης κρίνει
            throw new ConflictException("Υπάρχει ήδη τύπος αιτήματος με αυτό το όνομα.", e);
        }
    }

    private String checkedMitosId(String mitosId) {
        String id = Texts.trimToNull(mitosId);
        if (id != null) {
            catalogService.verifyMitosCode(id); // 400 αν δεν υπάρχει, 503 αν το MITOS δεν απαντά
        }
        return id;
    }

    private ApplicationType type(Long typeId) {
        return typeRepository.findById(typeId)
                .orElseThrow(() -> new NotFoundException("Ο τύπος αιτήματος δεν βρέθηκε."));
    }

    private static int deadline(Integer value, int fallback) {
        int d = value == null ? fallback : value;
        if (d < 1 || d > 365) {
            throw new BusinessRuleException("Η προθεσμία πρέπει να είναι 1-365 ημέρες.");
        }
        return d;
    }
}
