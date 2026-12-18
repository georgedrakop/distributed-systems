package com.hua.mygov.govapp.core.service.features.catalog;

import com.hua.mygov.govapp.core.model.entity.ApplicationType;
import com.hua.mygov.govapp.core.model.entity.DocumentRequirement;
import com.hua.mygov.govapp.core.model.repository.ApplicationTypeRepository;
import com.hua.mygov.govapp.core.model.repository.DocumentRequirementRepository;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.model.ServiceResults.ServiceDetails;
import com.hua.mygov.govapp.integration.dto.ProcedureDTO;
import com.hua.mygov.govapp.integration.exception.RemoteContractException;
import com.hua.mygov.govapp.integration.exception.RemoteNotFoundException;
import com.hua.mygov.govapp.integration.exception.RemoteRejectedException;
import com.hua.mygov.govapp.integration.exception.RemoteUnavailableException;
import com.hua.mygov.govapp.integration.ports.ProcedureReceiverPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * UC-03 Κατάλογος υπηρεσιών. Συνδυάζει τους τοπικούς τύπους αιτημάτων με τα στοιχεία της διαδικασίας
 * από το MITOS (GET μέσω ProcedureReceiverPort, ποτέ απευθείας HTTP).
 * <p>
 * Δύο διαφορετικές συμπεριφορές όταν το MITOS αποτύχει (ΠΑ-04, NFR-07):
 * <ul>
 *   <li>Προβολή καταλόγου: εμφανίζονται τα τοπικά στοιχεία με ένδειξη προσωρινής μη διαθεσιμότητας.</li>
 *   <li>Υποβολή αιτήματος ({@link #requireProcedure}): η εξαίρεση περνά προς τα πάνω (503) και η υποβολή
 *       δεν προχωρά με μη επιβεβαιωμένα δικαιολογητικά.</li>
 * </ul>
 * Οι κλήσεις στο MITOS γίνονται εκτός συναλλαγής βάσης.
 */
@Service
public class CatalogService {

    private static final Logger log = LoggerFactory.getLogger(CatalogService.class);

    private final ApplicationTypeRepository applicationTypeRepository;
    private final DocumentRequirementRepository requirementRepository;
    private final ProcedureReceiverPort procedurePort;

    public CatalogService(ApplicationTypeRepository applicationTypeRepository,
                          DocumentRequirementRepository requirementRepository,
                          ProcedureReceiverPort procedurePort) {
        this.applicationTypeRepository = applicationTypeRepository;
        this.requirementRepository = requirementRepository;
        this.procedurePort = procedurePort;
    }

    /** Λίστα ενεργών τύπων (χωρίς κλήση στο MITOS, ώστε η λίστα να ανοίγει πάντα). */
    @Transactional(readOnly = true)
    public List<ApplicationType> listActiveTypes() {
        return applicationTypeRepository.findByActiveTrueOrderByNameAsc();
    }

    @Transactional(readOnly = true)
    public ApplicationType getActiveType(Long typeId) {
        ApplicationType type = applicationTypeRepository.findById(typeId)
                .orElseThrow(() -> new NotFoundException("Ο τύπος αιτήματος δεν βρέθηκε."));
        if (!type.isActive()) {
            throw new NotFoundException("Ο τύπος αιτήματος δεν βρέθηκε.");
        }
        return type;
    }

    @Transactional(readOnly = true)
    public List<DocumentRequirement> getRequirements(Long typeId) {
        return requirementRepository.findByApplicationTypeIdOrderByNameAsc(typeId);
    }

    /**
     * Λεπτομέρειες υπηρεσίας για τη σελίδα του καταλόγου και τη φόρμα υποβολής (UC-03, UC-04 βήμα 2).
     * Δεν είναι @Transactional: οι αναγνώσεις της βάσης γίνονται σε δικές τους σύντομες συναλλαγές
     * (repository) και η κλήση στο MITOS εκτός συναλλαγής.
     */
    public ServiceDetails getServiceDetails(Long typeId) {
        ApplicationType type = getActiveType(typeId);
        List<DocumentRequirement> requirements = getRequirements(typeId);

        if (type.getMitosId() == null || type.getMitosId().isBlank()) {
            return new ServiceDetails(type, requirements, null, true, null);
        }
        try {
            ProcedureDTO procedure = procedurePort.ProcedureRequirments(type.getMitosId());
            return new ServiceDetails(type, requirements, procedure, true, null);
        } catch (RemoteNotFoundException e) {
            // Ο κωδικός που όρισε ο Admin δεν υπάρχει πια στο MITOS
            log.warn("Ο τύπος {} δείχνει σε άγνωστη διαδικασία MITOS {}", type.getId(), type.getMitosId());
            return new ServiceDetails(type, requirements, null, false,
                    "Η διαδικασία δεν βρέθηκε στο Εθνικό Μητρώο Διαδικασιών.");
        } catch (RemoteUnavailableException | RemoteContractException | RemoteRejectedException e) {
            log.warn("MITOS μη διαθέσιμο για τύπο {}: {}", type.getId(), e.getMessage());
            return new ServiceDetails(type, requirements, null, false,
                    "Δεν είναι δυνατή προσωρινά η ανάκτηση των στοιχείων της υπηρεσίας. Δοκιμάστε ξανά.");
        }
    }

    /**
     * Για την υποβολή (UC-04): επιστρέφει τη διαδικασία ή πετά εξαίρεση. ΔΕΝ «καταπίνει» βλάβες.
     *
     * @return null αν ο τύπος δεν συνδέεται με MITOS
     * @throws RemoteUnavailableException MITOS εκτός λειτουργίας μετά από bounded retry -> 503
     * @throws BusinessRuleException      ο κωδικός δεν υπάρχει στο MITOS
     */
    public ProcedureDTO requireProcedure(ApplicationType type) {
        if (type.getMitosId() == null || type.getMitosId().isBlank()) {
            return null;
        }
        try {
            return procedurePort.ProcedureRequirments(type.getMitosId());
        } catch (RemoteNotFoundException e) {
            throw new BusinessRuleException("Η διαδικασία του τύπου αιτήματος δεν βρέθηκε στο MITOS.");
        } catch (RemoteContractException e) {
            throw new RemoteUnavailableException("Μη έγκυρη απάντηση από το MITOS. Δοκιμάστε ξανά αργότερα.", e);
        }
    }

    /** Για τον Admin (UC-13): επιβεβαίωση ότι ο κωδικός MITOS υπάρχει πριν αποθηκευτεί. */
    public ProcedureDTO verifyMitosCode(String mitosId) {
        try {
            return procedurePort.ProcedureRequirments(mitosId);
        } catch (RemoteNotFoundException e) {
            throw new BusinessRuleException("Άγνωστος κωδικός διαδικασίας MITOS: " + mitosId);
        } catch (RemoteContractException e) {
            throw new RemoteUnavailableException("Μη έγκυρη απάντηση από το MITOS. Δοκιμάστε ξανά αργότερα.", e);
        }
    }
}
