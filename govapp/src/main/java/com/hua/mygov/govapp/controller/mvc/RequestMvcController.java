package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.model.entity.Application;
import com.hua.mygov.govapp.core.model.entity.ApplicationType;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.model.enums.CommentVisibility;
import com.hua.mygov.govapp.core.security.CurrentUserProvider;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.features.catalog.CatalogService;
import com.hua.mygov.govapp.core.service.features.request.RequestService;
import com.hua.mygov.govapp.core.service.features.request.RequestSubmissionService;
import com.hua.mygov.govapp.core.service.features.request.StaffRequestService;
import com.hua.mygov.govapp.core.service.model.FileUpload;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ApplicationFilter;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.Decision;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.SubmitApplicationCommand;
import com.hua.mygov.govapp.core.service.model.ServiceResults.CitizenApplicationView;
import com.hua.mygov.govapp.core.service.model.ServiceResults.DocumentFile;
import com.hua.mygov.govapp.core.service.model.ServiceResults.StaffApplicationView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * MVC Controller για τα αιτήματα πολιτών (UC-04, UC-06) και την επεξεργασία τους από υπαλλήλους (UC-08..UC-11).
 * Καλεί αποκλειστικά τα RequestService, RequestSubmissionService, StaffRequestService και το CatalogService.
 * Ο τρέχων χρήστης έρχεται από το CurrentUserProvider και ο ρόλος ελέγχεται με @PreAuthorize.
 * Τα σφάλματα των services στα POST χωρίς φόρμα τα χειρίζεται το MvcExceptionControllerAdvice
 * (flash errorMessage και επιστροφή στη σελίδα).
 */
@Controller
@RequestMapping("/requests")
public class RequestMvcController {

    private final RequestService requestService;
    private final RequestSubmissionService requestSubmissionService;
    private final StaffRequestService staffRequestService;
    private final CatalogService catalogService;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    public RequestMvcController(final RequestService requestService,
                                final RequestSubmissionService requestSubmissionService,
                                final StaffRequestService staffRequestService,
                                final CatalogService catalogService,
                                final CurrentUserProvider currentUserProvider,
                                final Clock clock) {
        if (requestService == null) throw new NullPointerException();
        if (requestSubmissionService == null) throw new NullPointerException();
        if (staffRequestService == null) throw new NullPointerException();
        if (catalogService == null) throw new NullPointerException();
        if (currentUserProvider == null) throw new NullPointerException();
        if (clock == null) throw new NullPointerException();
        this.requestService = requestService;
        this.requestSubmissionService = requestSubmissionService;
        this.staffRequestService = staffRequestService;
        this.catalogService = catalogService;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
    }

    /** Φόρμα υποβολής νέου αιτήματος από πολίτη (UC-04). Τα αρχεία έρχονται ως ξεχωριστά multipart πεδία. */
    public record SubmitRequestForm(
            @NotNull(message = "Επιλέξτε υπηρεσία") Long applicationTypeId,
            @Size(max = 2000, message = "Έως 2000 χαρακτήρες") String description,
            String idempotencyKey
    ) {}

    // ------------------------------------------------------------------ Πολίτης (UC-04, UC-06)

    /** Τα αιτήματά μου και φόρμα νέου αιτήματος. Με ?typeId= εμφανίζονται τα δικαιολογητικά της υπηρεσίας. */
    @GetMapping
    @PreAuthorize("hasRole('CITIZEN')")
    public String myRequests(@RequestParam(required = false) final Long typeId, final Model model) {
        final long citizenId = this.currentUserProvider.requiredCitizenId();
        if (!model.containsAttribute("submitForm")) {
            // A2: νέο κλειδί idempotency κάθε φορά που ανοίγει η φόρμα
            model.addAttribute("submitForm", new SubmitRequestForm(typeId, "", UUID.randomUUID().toString()));
        }
        this.populateCitizenList(model, citizenId, typeId);
        return "requests/list";
    }

    /** Υποβολή νέου αιτήματος με δικαιολογητικά (UC-04). */
    @PostMapping
    @PreAuthorize("hasRole('CITIZEN')")
    public String submitRequest(@Valid @ModelAttribute("submitForm") final SubmitRequestForm form,
                                final BindingResult bindingResult,
                                @RequestParam(name = "files", required = false) final List<MultipartFile> files,
                                final HttpServletRequest request,
                                final RedirectAttributes redirect,
                                final Model model) {
        final long citizenId = this.currentUserProvider.requiredCitizenId();
        // getParameterValues και όχι @RequestParam List<String>: με ένα μόνο δικαιολογητικό το Spring θα
        // έσπαγε ένα όνομα με κόμμα («Ταυτότητα, διαβατήριο») σε δύο τιμές και θα χαλούσε την αντιστοίχιση.
        final String[] typeValues = request.getParameterValues("documentTypes");
        final List<String> documentTypes = typeValues == null ? List.of() : List.of(typeValues);
        if (bindingResult.hasErrors()) {
            model.addAttribute("errorMessage", "Ελέγξτε τα στοιχεία του αιτήματος.");
            this.populateCitizenList(model, citizenId, form.applicationTypeId());
            return "requests/list";
        }
        try {
            final Application created = this.requestSubmissionService.submit(citizenId, new SubmitApplicationCommand(
                    form.applicationTypeId(),
                    form.description(),
                    toFileUploads(files, documentTypes),
                    form.idempotencyKey()));
            redirect.addFlashAttribute("successMessage",
                    "Το αίτημα υποβλήθηκε με αριθμό πρωτοκόλλου " + created.getProtocolnumber() + ".");
            return "redirect:/requests/" + created.getId();
        } catch (BusinessRuleException | ConflictException | NotFoundException e) {
            // Μένουμε στη φόρμα με την περιγραφή που έγραψε· τα αρχεία πρέπει να επιλεγούν ξανά
            model.addAttribute("errorMessage", e.getMessage() + " Επιλέξτε ξανά τα αρχεία πριν υποβάλετε.");
            this.populateCitizenList(model, citizenId, form.applicationTypeId());
            return "requests/list";
        }
    }

    /** Λεπτομέρειες αιτήματος πολίτη: δικαιολογητικά, δημόσια σχόλια, ιστορικό (UC-06). */
    @GetMapping("/{applicationId}")
    @PreAuthorize("hasRole('CITIZEN')")
    public String viewMyRequest(@PathVariable final Long applicationId, final Model model) {
        final long citizenId = this.currentUserProvider.requiredCitizenId();
        final CitizenApplicationView view = this.requestService.getMyApplication(citizenId, applicationId);
        model.addAttribute("pageTitle", "Αίτημα " + view.application().getProtocolnumber());
        model.addAttribute("view", view);
        model.addAttribute("requirements",
                this.catalogService.getRequirements(view.application().getApplicationtype().getId()));
        return "requests/details";
    }

    /** Προσθήκη ή αντικατάσταση δικαιολογητικού σε εκκρεμές αίτημα. */
    @PostMapping("/{applicationId}/documents")
    @PreAuthorize("hasRole('CITIZEN')")
    public String addDocument(@PathVariable final Long applicationId,
                              @RequestParam(name = "file", required = false) final MultipartFile file,
                              @RequestParam("documentType") final String documentType,
                              final RedirectAttributes redirect) {
        final long citizenId = this.currentUserProvider.requiredCitizenId();
        final FileUpload upload = toFileUpload(file, documentType);
        if (upload == null) {
            throw new BusinessRuleException("Επιλέξτε αρχείο για να το ανεβάσετε.");
        }
        this.requestSubmissionService.addDocument(citizenId, applicationId, upload);
        redirect.addFlashAttribute("successMessage", "Το δικαιολογητικό «" + documentType + "» ανέβηκε.");
        return "redirect:/requests/" + applicationId;
    }

    /**
     * Λήψη δικαιολογητικού. Τον έλεγχο δικαιωμάτων (ιδιοκτήτης, υπάλληλος του τμήματος ή admin) τον κάνει
     * το service· εδώ ο ίδιος κατάλογος ρόλων με το service.
     */
    @GetMapping("/documents/{documentId}/download")
    @PreAuthorize("hasAnyRole('CITIZEN','EMPLOYEE','ADMIN')")
    public ResponseEntity<Resource> downloadDocument(@PathVariable final Long documentId) {
        final long actorId = this.currentUserProvider.requireCurrentUser().id();
        final DocumentFile file = this.requestService.getDocumentFile(actorId, documentId);
        return WebFiles.download(file, file.document().getDocumentName(), file.document().getContentType());
    }

    // ------------------------------------------------------------------ Υπάλληλος (UC-08..UC-11)

    /** Αιτήματα του τμήματος του υπαλλήλου με φίλτρα (UC-08). */
    @GetMapping("/department")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public String departmentRequests(
            @RequestParam(required = false) final Long applicationTypeId,
            @RequestParam(required = false) final Applicationstatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate toDate,
            @RequestParam(required = false) final Boolean overdue,
            @RequestParam(defaultValue = "false") final boolean onlyAssignedToMe,
            final Model model) {
        final long employeeId = this.currentUserProvider.requiredEmployeeId();
        // Οι ημερομηνίες του φίλτρου είναι σε ώρα Δήμου (app.zone), όχι UTC
        final Instant from = fromDate == null ? null : fromDate.atStartOfDay(this.clock.getZone()).toInstant();
        final Instant to = toDate == null ? null : toDate.plusDays(1).atStartOfDay(this.clock.getZone()).toInstant();
        // Χωρίς τσεκ στο «Εκπρόθεσμα» = όλα (null), όχι μόνο τα εμπρόθεσμα (false)
        final ApplicationFilter filter = new ApplicationFilter(
                applicationTypeId, status, from, to, Boolean.TRUE.equals(overdue) ? Boolean.TRUE : null, onlyAssignedToMe);
        model.addAttribute("pageTitle", "Αιτήματα τμήματος");
        model.addAttribute("types", this.catalogService.listActiveTypes());
        model.addAttribute("applications", this.staffRequestService.searchForDepartment(employeeId, filter));
        return "requests/department";
    }

    /** Λεπτομέρειες αιτήματος για υπάλληλο, μαζί με τα εσωτερικά σχόλια (UC-08). */
    @GetMapping("/department/{applicationId}")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public String viewForStaff(@PathVariable final Long applicationId, final Model model) {
        final long employeeId = this.currentUserProvider.requiredEmployeeId();
        final StaffApplicationView view = this.staffRequestService.getForStaff(employeeId, applicationId);
        model.addAttribute("pageTitle", "Αίτημα " + view.application().getProtocolnumber());
        model.addAttribute("view", view);
        return "requests/staff-details";
    }

    /** Ανάθεση σε υπάλληλο ή στον εαυτό του (assigneeId κενό) (UC-09). */
    @PostMapping("/department/{applicationId}/assign")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public String assignRequest(@PathVariable final Long applicationId,
                                @RequestParam(required = false) final Long assigneeId,
                                final RedirectAttributes redirect) {
        final long employeeId = this.currentUserProvider.requiredEmployeeId();
        this.staffRequestService.assign(employeeId, applicationId, assigneeId);
        redirect.addFlashAttribute("successMessage", "Η ανάθεση καταχωρίστηκε.");
        return "redirect:/requests/department/" + applicationId;
    }

    /** Σχόλιο PUBLIC (το βλέπει ο πολίτης) ή INTERNAL (UC-10). */
    @PostMapping("/department/{applicationId}/comments")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public String addComment(@PathVariable final Long applicationId,
                             @RequestParam(required = false) final String text,
                             @RequestParam(defaultValue = "INTERNAL") final CommentVisibility visibility,
                             final RedirectAttributes redirect) {
        final long employeeId = this.currentUserProvider.requiredEmployeeId();
        this.staffRequestService.addComment(employeeId, applicationId, text, visibility);
        redirect.addFlashAttribute("successMessage", visibility == CommentVisibility.PUBLIC
                ? "Το σχόλιο προστέθηκε και το βλέπει ο πολίτης."
                : "Το εσωτερικό σχόλιο προστέθηκε.");
        return "redirect:/requests/department/" + applicationId;
    }

    /** Έγκριση ή απόρριψη αιτήματος (UC-11). */
    @PostMapping("/department/{applicationId}/decide")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public String decideRequest(@PathVariable final Long applicationId,
                                @RequestParam(required = false) final Decision decision,
                                @RequestParam(required = false) final String reason,
                                final RedirectAttributes redirect) {
        final long employeeId = this.currentUserProvider.requiredEmployeeId();
        if (decision == null) {
            throw new BusinessRuleException("Επιλέξτε έγκριση ή απόρριψη.");
        }
        this.staffRequestService.decide(employeeId, applicationId, decision, reason);
        redirect.addFlashAttribute("successMessage",
                decision == Decision.APPROVE ? "Το αίτημα εγκρίθηκε." : "Το αίτημα απορρίφθηκε.");
        return "redirect:/requests/department/" + applicationId;
    }

    // ------------------------------------------------------------------ Βοηθητικά

    /** Γεμίζει τη σελίδα requests/list. Χρησιμοποιείται και όταν ξαναδείχνουμε τη φόρμα μετά από σφάλμα. */
    private void populateCitizenList(final Model model, final long citizenId, final Long typeId) {
        model.addAttribute("pageTitle", "Τα αιτήματά μου");
        model.addAttribute("applications", this.requestService.getMyApplications(citizenId));
        model.addAttribute("activeTypes", this.catalogService.listActiveTypes());
        // Πάντα λίστα (ίσως κενή): έτσι το template δείχνει τη ροή «υπηρεσία → δικαιολογητικά»
        model.addAttribute("requirements", List.of());
        if (typeId != null) {
            try {
                final ApplicationType type = this.catalogService.getActiveType(typeId);
                model.addAttribute("selectedType", type);
                model.addAttribute("requirements", this.catalogService.getRequirements(type.getId()));
            } catch (NotFoundException | BusinessRuleException e) {
                model.addAttribute("errorMessage", e.getMessage());
            }
        }
    }

    private static List<FileUpload> toFileUploads(final List<MultipartFile> files, final List<String> documentTypes) {
        final List<FileUpload> result = new ArrayList<>();
        if (files == null) return result;
        for (int i = 0; i < files.size(); i++) {
            final String type = documentTypes != null && i < documentTypes.size() ? documentTypes.get(i) : null;
            final FileUpload upload = toFileUpload(files.get(i), type);
            if (upload != null) result.add(upload);
        }
        return result;
    }

    /** @return null αν δεν επιλέχθηκε αρχείο */
    private static FileUpload toFileUpload(final MultipartFile file, final String documentType) {
        return WebFiles.toUpload(file, documentType);
    }
}
