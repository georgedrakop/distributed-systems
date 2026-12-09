package com.hua.mygov.govapp.core.service.fixture;

import com.hua.mygov.govapp.core.model.entity.ApplicationType;
import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.DocumentRequirement;
import com.hua.mygov.govapp.core.model.repository.ApplicationTypeRepository;
import com.hua.mygov.govapp.core.model.repository.DepartmentRepository;
import com.hua.mygov.govapp.core.model.repository.DocumentRequirementRepository;

import jakarta.annotation.PostConstruct;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Υπηρεσίες (τύποι αιτημάτων) με τα δικαιολογητικά τους. Χωρίς κωδικό MITOS, ώστε η εκκίνηση να μην κάνει
 * εξωτερικές κλήσεις· ο Admin τον ορίζει από τη σελίδα της υπηρεσίας και μπορεί να εισαγάγει από εκεί τα
 * δικαιολογητικά του MITOS.
 */
@Component
public final class ApplicationTypeFixture {

    private static final Logger LOGGER = LoggerFactory.getLogger(ApplicationTypeFixture.class);

    private final ApplicationTypeRepository typeRepository;
    private final DocumentRequirementRepository requirementRepository;
    private final DepartmentRepository departmentRepository;

    private int requirements = 0;

    /**
     * Το {@code DepartmentFixture} δηλώνεται ως εξάρτηση μόνο για τη σειρά: ο Spring το αρχικοποιεί (και τρέχει
     * το {@code @PostConstruct} του) πριν από αυτό εδώ, άρα τα τμήματα υπάρχουν ήδη.
     */
    public ApplicationTypeFixture(final ApplicationTypeRepository typeRepository,
                                  final DocumentRequirementRepository requirementRepository,
                                  final DepartmentRepository departmentRepository,
                                  final DepartmentFixture departmentFixture) {
        this.typeRepository = typeRepository;
        this.requirementRepository = requirementRepository;
        this.departmentRepository = departmentRepository;
    }

    @PostConstruct
    public void run() {
        if (this.typeRepository.count() > 0) {
            return;
        }
        final ApplicationType residence = type("Βεβαίωση μόνιμης κατοικίας",
                "Πιστοποιεί τη διεύθυνση κατοικίας σας για χρήση σε δημόσιες υπηρεσίες.",
                DepartmentFixture.REGISTRY, 5);
        requirement(residence, "Αντίγραφο ταυτότητας", true, "Και οι δύο όψεις, ευκρινές αντίγραφο.");
        requirement(residence, "Λογαριασμός ΔΕΚΟ", true, "Πρόσφατος, έως τριών μηνών, στο όνομά σας.");
        requirement(residence, "Μισθωτήριο συμβόλαιο", false, "Μόνο αν μένετε με ενοίκιο.");

        final ApplicationType excavation = type("Άδεια τομής οδοστρώματος",
                "Άδεια για εργασίες που χρειάζονται τομή σε δημοτικό δρόμο ή πεζοδρόμιο.",
                DepartmentFixture.TECHNICAL, 20);
        requirement(excavation, "Τοπογραφικό διάγραμμα", true, "Με σημειωμένη τη θέση και το μήκος της τομής.");
        requirement(excavation, "Υπεύθυνη δήλωση αποκατάστασης", true, null);

        final ApplicationType allowance = type("Αίτηση έκτακτου βοηθήματος",
                "Οικονομική στήριξη για νοικοκυριά σε έκτακτη ανάγκη.",
                DepartmentFixture.SOCIAL, 15);
        requirement(allowance, "Εκκαθαριστικό εφορίας", true, "Του τελευταίου οικονομικού έτους.");
        requirement(allowance, "Βεβαίωση ανεργίας", false, "Αν υπάρχει.");

        LOGGER.info("{} application types created", 3);
        LOGGER.info("{} document requirements created", this.requirements);
    }

    private ApplicationType type(final String name, final String description,
                                 final String departmentName, final int deadlineDays) {
        final Department department = this.departmentRepository.findByName(departmentName).orElse(null);
        final ApplicationType t = new ApplicationType();
        t.setName(name);
        t.setDescription(description);
        t.setDepartment(department);
        t.setDeadlineDays(deadlineDays);
        t.setActive(true);
        return this.typeRepository.save(t);
    }

    private void requirement(final ApplicationType type, final String name,
                             final boolean mandatory, final String instructions) {
        final DocumentRequirement r = new DocumentRequirement();
        r.setApplicationType(type);
        r.setName(name);
        r.setMandatory(mandatory);
        r.setInstructions(instructions);
        this.requirementRepository.save(r);
        this.requirements++;
    }
}
