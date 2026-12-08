package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.model.enums.CommentVisibility;
import com.hua.mygov.govapp.core.service.CatalogService;
import com.hua.mygov.govapp.core.service.RequestService;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.ForbiddenException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.model.FileUpload;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ApplicationFilter;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.Decision;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.SubmitApplicationCommand;
import com.hua.mygov.govapp.core.service.model.ServiceResults.CitizenApplicationView;
import com.hua.mygov.govapp.core.service.model.ServiceResults.DocumentFile;
import com.hua.mygov.govapp.core.service.model.ServiceResults.StaffApplicationView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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

import java.io.IOException;
import java.nio.file.Files;
import java.security.Principal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * MVC Controller για τα αιτήματα πολιτών (UC-04, UC-06) και την επεξεργασία από υπαλλήλους (UC-08..UC-11).
 * Καλεί αποκλειστικά το RequestService (και το CatalogService για ενεργούς τύπους αιτημάτων).
 */
@Controller
@RequestMapping("/requests")
public class RequestMvcController {

    private final RequestService requestService;
    private final CatalogService catalogService;

    // Constructor injection των services (χωρίς Repository)
    public RequestMvcController(RequestService requestService, CatalogService catalogService) {
        this.requestService = requestService;
        this.catalogService = catalogService;
    }

    /**
     * Φόρμα υποβολής νέου αιτήματος από πολίτη (UC-04).
     */
    public record SubmitRequestForm(
            @NotNull(message = "Επιλέξτε τύπο αιτήματος") Long applicationTypeId,
            @Size(max = 2000, message = "Έως 2000 χαρακτήρες") String description,
            String idempotencyKey
    ) {}

    // ------------------------------------------------------------------ Πολίτης (UC-04, UC-06)

    /**
     * Λίστα αιτημάτων πολίτη και φόρμα υποβολής νέου αιτήματος (GET /requests).
     */
    @GetMapping
    public String myRequests(Principal principal, Model model) {
        model.addAttribute("pageTitle", "Τα Αιτήματά μου");
        model.addAttribute("activeTypes", catalogService.listActiveTypes());

        if (!model.containsAttribute("submitForm")) {
            model.addAttribute("submitForm", new SubmitRequestForm(null, "", UUID.randomUUID().toString()));
        }

        try {
            Long citizenId = resolveCurrentUserId(principal);
            model.addAttribute("applications", requestService.getMyApplications(citizenId));
        } catch (ForbiddenException | NotFoundException | BusinessRuleException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
        }

        return "requests/list";
    }

    /**
     * Υποβολή νέου αιτήματος με δικαιολογητικά (POST /requests).
     */
    @PostMapping
    public String submitRequest(
            @Valid @ModelAttribute("submitForm") SubmitRequestForm form,
            BindingResult bindingResult,
            @RequestParam(name = "files", required = false) List<MultipartFile> files,
            @RequestParam(name = "documentTypes", required = false) List<String> documentTypes,
            Principal principal,
            RedirectAttributes redirectAttributes,
            Model model
    ) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("pageTitle", "Τα Αιτήματά μου");
            model.addAttribute("activeTypes", catalogService.listActiveTypes());
            model.addAttribute("errorMessage", "Ελέγξτε τα στοιχεία του αιτήματος.");
            return "requests/list";
        }

        try {
            Long citizenId = resolveCurrentUserId(principal);
            List<FileUpload> uploads = toFileUploads(files, documentTypes);

            SubmitApplicationCommand cmd = new SubmitApplicationCommand(
                    form.applicationTypeId(),
                    form.description(),
                    uploads,
                    form.idempotencyKey()
            );

            var created = requestService.submit(citizenId, cmd);
            redirectAttributes.addFlashAttribute(
                    "successMessage",
                    "Το αίτημα υποβλήθηκε με αριθμό πρωτοκόλλου " + created.getProtocolnumber() + "."
            );
            return "redirect:/requests/" + created.getId();
        } catch (IOException ex) {
            model.addAttribute("pageTitle", "Τα Αιτήματά μου");
            model.addAttribute("activeTypes", catalogService.listActiveTypes());
            model.addAttribute("errorMessage", "Αποτυχία ανάγνωσης συνημμένων αρχείων.");
            return "requests/list";
        } catch (ForbiddenException | NotFoundException | ConflictException | BusinessRuleException ex) {
            model.addAttribute("pageTitle", "Τα Αιτήματά μου");
            model.addAttribute("activeTypes", catalogService.listActiveTypes());
            model.addAttribute("errorMessage", ex.getMessage());
            return "requests/list";
        }
    }

    /**
     * Προβολή λεπτομερειών αιτήματος πολίτη (έγγραφα, δημόσια σχόλια, ιστορικό) (UC-06).
     */
    @GetMapping("/{applicationId}")
    public String viewMyRequest(
            @PathVariable Long applicationId,
            Principal principal,
            RedirectAttributes redirectAttributes,
            Model model
    ) {
        try {
            Long citizenId = resolveCurrentUserId(principal);
            CitizenApplicationView view = requestService.getMyApplication(citizenId, applicationId);
            model.addAttribute("pageTitle", "Αίτημα " + view.application().getProtocolnumber());
            model.addAttribute("view", view);
            return "requests/details";
        } catch (ForbiddenException | NotFoundException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/requests";
        }
    }

    /**
     * Συμπλήρωση νέου δικαιολογητικού σε εκκρεμές αίτημα (POST /requests/{applicationId}/documents).
     */
    @PostMapping("/{applicationId}/documents")
    public String addDocument(
            @PathVariable Long applicationId,
            @RequestParam("file") MultipartFile file,
            @RequestParam("documentType") String documentType,
            Principal principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Long citizenId = resolveCurrentUserId(principal);
            FileUpload upload = toSingleFileUpload(file, documentType);
            requestService.addDocument(citizenId, applicationId, upload);
            redirectAttributes.addFlashAttribute("successMessage", "Το δικαιολογητικό προστέθηκε.");
        } catch (IOException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", "Αποτυχία ανάγνωσης αρχείου.");
        } catch (ForbiddenException | NotFoundException | ConflictException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/requests/" + applicationId;
    }

    /**
     * Λήψη δικαιολογητικού με έλεγχο δικαιωμάτων από το RequestService.
     */
    @GetMapping("/documents/{documentId}/download")
    public ResponseEntity<Resource> downloadDocument(
            @PathVariable Long documentId,
            Principal principal
    ) throws IOException {
        Long actorId = resolveCurrentUserId(principal);
        DocumentFile docFile = requestService.getDocumentFile(actorId, documentId);
        Resource resource = new FileSystemResource(docFile.path());

        String detectedType = Files.probeContentType(docFile.path());
        MediaType mediaType = (detectedType != null)
                ? MediaType.parseMediaType(detectedType)
                : MediaType.APPLICATION_OCTET_STREAM;

        String filename = docFile.document() != null && docFile.document().getDocumentName() != null
                ? docFile.document().getDocumentName()
                : docFile.path().getFileName().toString();

        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(resource);
    }

    // ------------------------------------------------------------------ Υπάλληλος (UC-08..UC-11)

    /**
     * Αναζήτηση/λίστα αιτημάτων του τμήματος του υπαλλήλου με φίλτρα (UC-08).
     */
    @GetMapping("/department")
    public String departmentRequests(
            @RequestParam(required = false) Long applicationTypeId,
            @RequestParam(required = false) Applicationstatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) Boolean overdue,
            @RequestParam(defaultValue = "false") boolean onlyAssignedToMe,
            Principal principal,
            Model model
    ) {
        model.addAttribute("pageTitle", "Αιτήματα Τμήματος");

        Instant from = fromDate == null ? null : fromDate.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant to = toDate == null ? null : toDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        ApplicationFilter filter = new ApplicationFilter(applicationTypeId, status, from, to, overdue, onlyAssignedToMe);

        try {
            Long employeeId = resolveCurrentUserId(principal);
            model.addAttribute("applications", requestService.searchForDepartment(employeeId, filter));
        } catch (ForbiddenException | NotFoundException | BusinessRuleException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
        }

        return "requests/department";
    }

    /**
     * Προβολή λεπτομερειών αιτήματος για υπάλληλο (περιλαμβάνει και INTERNAL σχόλια) (UC-08).
     */
    @GetMapping("/department/{applicationId}")
    public String viewForStaff(
            @PathVariable Long applicationId,
            Principal principal,
            RedirectAttributes redirectAttributes,
            Model model
    ) {
        try {
            Long employeeId = resolveCurrentUserId(principal);
            StaffApplicationView view = requestService.getForStaff(employeeId, applicationId);
            model.addAttribute("pageTitle", "Επεξεργασία Αιτήματος " + view.application().getProtocolnumber());
            model.addAttribute("view", view);
            return "requests/staff-details";
        } catch (ForbiddenException | NotFoundException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/requests/department";
        }
    }

    /**
     * Ανάθεση αιτήματος σε υπάλληλο ή στον εαυτό του (assigneeId null) (UC-09).
     */
    @PostMapping("/department/{applicationId}/assign")
    public String assignRequest(
            @PathVariable Long applicationId,
            @RequestParam(required = false) Long assigneeId,
            Principal principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Long employeeId = resolveCurrentUserId(principal);
            requestService.assign(employeeId, applicationId, assigneeId);
            redirectAttributes.addFlashAttribute("successMessage", "Η ανάθεση καταχωρήθηκε.");
        } catch (ForbiddenException | NotFoundException | ConflictException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/requests/department/" + applicationId;
    }

    /**
     * Προσθήκη σχολίου PUBLIC ή INTERNAL (UC-10).
     */
    @PostMapping("/department/{applicationId}/comments")
    public String addComment(
            @PathVariable Long applicationId,
            @RequestParam String text,
            @RequestParam(defaultValue = "INTERNAL") CommentVisibility visibility,
            Principal principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Long employeeId = resolveCurrentUserId(principal);
            requestService.addComment(employeeId, applicationId, text, visibility);
            redirectAttributes.addFlashAttribute("successMessage", "Το σχόλιο προστέθηκε.");
        } catch (ForbiddenException | NotFoundException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/requests/department/" + applicationId;
    }

    /**
     * Έγκριση ή απόρριψη αιτήματος (UC-11).
     */
    @PostMapping("/department/{applicationId}/decide")
    public String decideRequest(
            @PathVariable Long applicationId,
            @RequestParam Decision decision,
            @RequestParam(required = false) String reason,
            Principal principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Long employeeId = resolveCurrentUserId(principal);
            requestService.decide(employeeId, applicationId, decision, reason);
            redirectAttributes.addFlashAttribute("successMessage", "Η απόφαση καταχωρήθηκε.");
        } catch (ForbiddenException | NotFoundException | ConflictException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/requests/department/" + applicationId;
    }

    // ------------------------------------------------------------------ Βοηθητικά

    private List<FileUpload> toFileUploads(List<MultipartFile> files, List<String> documentTypes) throws IOException {
        if (files == null || files.isEmpty()) {
            return List.of();
        }
        List<FileUpload> result = new ArrayList<>();
        for (int i = 0; i < files.size(); i++) {
            MultipartFile f = files.get(i);
            if (f == null || f.isEmpty()) {
                continue;
            }
            String docType = (documentTypes != null && i < documentTypes.size()) ? documentTypes.get(i) : null;
            result.add(new FileUpload(f.getOriginalFilename(), f.getContentType(), f.getSize(), f.getBytes(), docType));
        }
        return result;
    }

    private FileUpload toSingleFileUpload(MultipartFile file, String documentType) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new BusinessRuleException("Επιλέξτε αρχείο δικαιολογητικού.");
        }
        return new FileUpload(file.getOriginalFilename(), file.getContentType(), file.getSize(), file.getBytes(), documentType);
    }

    /**
     * Επιστρέφει το ID του συνδεδεμένου χρήστη.
     * Σύνδεσέ το με το δικό σας UserDetails ή μέθοδο εύρεσης ID από service.
     */
    private Long resolveCurrentUserId(Principal principal) {
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            throw new ForbiddenException("Απαιτείται σύνδεση χρήστη.");
        }
        throw new ForbiddenException(
                "Συνδέστε το resolveCurrentUserId με το ID του χρήστη '" + principal.getName() + "'."
        );
    }
}