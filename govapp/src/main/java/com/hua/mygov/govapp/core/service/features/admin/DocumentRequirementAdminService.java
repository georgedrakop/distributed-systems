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
import com.hua.mygov.govapp.core.service.model.ServiceCommands.RequirementCommand;
import com.hua.mygov.govapp.core.service.model.ServiceResults.MitosImportResult;
import com.hua.mygov.govapp.integration.dto.ProcedureDTO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * UC-13 δικαιολογητικά ανά τύπο αιτήματος: χειροκίνητη προσθήκη/αφαίρεση και εισαγωγή από το MITOS.
 * Μόνο για ADMIN (T19, T20).
 */
@Service
public class DocumentRequirementAdminService {

    /** Μέγιστο μήκος ονόματος δικαιολογητικού (όσο και το πεδίο της φόρμας). */
    static final int MAX_REQUIREMENT_NAME = 120;

    private final ApplicationTypeRepository typeRepository;
    private final DocumentRequirementRepository requirementRepository;
    private final CatalogService catalogService;
    private final ActorLoader actors;

    public DocumentRequirementAdminService(ApplicationTypeRepository typeRepository,
                                           DocumentRequirementRepository requirementRepository,
                                           CatalogService catalogService,
                                           ActorLoader actors) {
        this.typeRepository = typeRepository;
        this.requirementRepository = requirementRepository;
        this.catalogService = catalogService;
        this.actors = actors;
    }

    // ------------------------------------------------------------------ UC-13 δικαιολογητικά

    @Transactional(readOnly = true)
    public List<DocumentRequirement> listRequirements(Long adminId, Long typeId) {
        actors.requireRole(adminId, Role.ADMIN);
        type(typeId);
        return requirementRepository.findByApplicationTypeIdOrderByNameAsc(typeId);
    }

    /**
     * Εισαγωγή δικαιολογητικών από το MITOS (UC-13). GET στη διαδικασία του τύπου και μετατροπή κάθε
     * {@code process_evidence} σε {@link DocumentRequirement}, ώστε ο Admin να μην τα πληκτρολογεί.
     * Τα αποτελέσματα είναι πρόταση: ο Admin μετά διορθώνει, σβήνει ή αλλάζει τα υποχρεωτικά.
     * <ul>
     *   <li>Το GET γίνεται εκτός συναλλαγής· οι εγγραφές μπαίνουν όλες μαζί ({@code saveAll}, μία συναλλαγή).</li>
     *   <li>Όσα υπάρχουν ήδη με το ίδιο όνομα παραλείπονται, άρα η επανάληψη είναι ασφαλής.</li>
     *   <li>MITOS εκτός λειτουργίας: {@code RemoteUnavailableException} και καμία αλλαγή.</li>
     * </ul>
     */
    public MitosImportResult importRequirementsFromMitos(Long adminId, Long typeId) {
        actors.requireRole(adminId, Role.ADMIN);
        ApplicationType type = type(typeId);
        if (type.getMitosId() == null || type.getMitosId().isBlank()) {
            throw new BusinessRuleException("Ορίστε πρώτα τον κωδικό MITOS της υπηρεσίας.");
        }
        ProcedureDTO procedure = catalogService.requireProcedure(type);
        String title = procedure.titleEl() != null ? procedure.titleEl() : procedure.titleEn();
        if (procedure.evidences() == null || procedure.evidences().isEmpty()) {
            String summary = procedure.evidencesSummary() != null ? " (" + procedure.evidencesSummary() + ")" : "";
            throw new BusinessRuleException("Το MITOS δεν δίνει δικαιολογητικά για αυτή τη διαδικασία" + summary + ".");
        }

        Set<String> existing = new HashSet<>();
        requirementRepository.findByApplicationTypeIdOrderByNameAsc(typeId)
                .forEach(r -> existing.add(r.getName().toLowerCase(Locale.ROOT)));

        List<DocumentRequirement> toAdd = new ArrayList<>();
        int skipped = 0;
        for (ProcedureDTO.Evidence ev : procedure.evidences()) {
            String text = Texts.trimToNull(ev.description()) != null ? Texts.trimToNull(ev.description())
                    : Texts.trimToNull(ev.type());
            if (text == null) {
                skipped++;
                continue;
            }
            String name = shorten(text, MAX_REQUIREMENT_NAME);
            if (!existing.add(name.toLowerCase(Locale.ROOT))) {
                skipped++;
                continue;
            }
            DocumentRequirement r = new DocumentRequirement();
            r.setApplicationType(type);
            r.setName(name);
            r.setMandatory(true);
            String instructions = name.equals(text) ? null : text;
            if (Texts.trimToNull(ev.type()) != null && !ev.type().trim().equals(text)) {
                instructions = instructions == null ? "Κατηγορία MITOS: " + ev.type().trim()
                        : instructions + " · Κατηγορία MITOS: " + ev.type().trim();
            }
            r.setInstructions(instructions == null ? null : shorten(instructions, 2000));
            toAdd.add(r);
        }
        try {
            requirementRepository.saveAll(toAdd);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new ConflictException("Τα δικαιολογητικά άλλαξαν ταυτόχρονα. Δοκιμάστε ξανά.", e);
        }
        return new MitosImportResult(toAdd.size(), skipped, title);
    }

    /** Κόβει σε όριο λέξης και προσθέτει «…» όταν το κείμενο είναι μεγαλύτερο από {@code max}. */
    static String shorten(String text, int max) {
        String t = text.replaceAll("\\s+", " ").trim();
        if (t.length() <= max) {
            return t;
        }
        int cut = t.lastIndexOf(' ', max - 1);
        if (cut < max / 2) {
            cut = max - 1;
        }
        return t.substring(0, cut).trim() + "…";
    }

    @Transactional
    public DocumentRequirement addRequirement(Long adminId, Long typeId, RequirementCommand cmd) {
        actors.requireRole(adminId, Role.ADMIN);
        ApplicationType type = type(typeId);
        String name = AdminInputs.required(cmd.name(), "Το όνομα δικαιολογητικού");
        if (requirementRepository.existsByApplicationTypeIdAndName(typeId, name)) {
            throw new ConflictException("Το δικαιολογητικό υπάρχει ήδη για αυτόν τον τύπο.");
        }
        DocumentRequirement r = new DocumentRequirement();
        r.setApplicationType(type);
        r.setName(name);
        r.setMandatory(cmd.mandatory());
        r.setInstructions(Texts.trimToNull(cmd.instructions()));
        return requirementRepository.save(r);
    }

    /**
     * Αφαίρεση δικαιολογητικού. Τα ήδη ανεβασμένα έγγραφα κρατούν το documentType τους, επειδή
     * το Document δεν έχει FK στην απαίτηση.
     */
    @Transactional
    public Long removeRequirement(Long adminId, Long requirementId) {
        actors.requireRole(adminId, Role.ADMIN);
        DocumentRequirement r = requirementRepository.findById(requirementId)
                .orElseThrow(() -> new NotFoundException("Το δικαιολογητικό δεν βρέθηκε."));
        Long typeId = r.getApplicationType().getId();
        requirementRepository.delete(r);
        return typeId; // για να επιστρέψει ο controller στη σελίδα του τύπου
    }

    // ------------------------------------------------------------------ βοηθητικά

    private ApplicationType type(Long typeId) {
        return typeRepository.findById(typeId)
                .orElseThrow(() -> new NotFoundException("Ο τύπος αιτήματος δεν βρέθηκε."));
    }
}
