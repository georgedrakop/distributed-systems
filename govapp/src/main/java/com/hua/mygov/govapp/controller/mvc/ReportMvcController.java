package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.model.enums.Problemstatus;
import com.hua.mygov.govapp.core.service.ReportService;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.ForbiddenException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.model.FileUpload;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ProblemReportCommand;
import com.hua.mygov.govapp.core.service.model.ServiceResults.DocumentFile;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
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

/**
 * MVC Controller για τις αναφορές προβλημάτων (UC-05).
 * Καλεί αποκλειστικά το ReportService για επιχειρησιακή λογική, αρχεία και κανόνες BR-03 / BR-05.
 */
@Controller
@RequestMapping("/reports")
public class ReportMvcController {

    private final ReportService reportService;

    // Constructor injection του ReportService (όχι Repository)
    public ReportMvcController(ReportService reportService) {
        this.reportService = reportService;
    }

    /**
     * Φόρμα υποβολής νέας αναφοράς προβλήματος από πολίτη (UC-05).
     */
    public record CreateReportForm(
            @NotNull(message = "Επιλέξτε αρμόδιο τμήμα/κατηγορία") Long departmentId,
            @NotBlank(message = "Ο τίτλος είναι υποχρεωτικός")
            @Size(max = 200, message = "Έως 200 χαρακτήρες") String title,
            @NotBlank(message = "Η περιγραφή είναι υποχρεωτική")
            @Size(max = 2000, message = "Έως 2000 χαρακτήρες") String description,
            @NotBlank(message = "Η τοποθεσία/διεύθυνση είναι υποχρεωτική")
            @Size(max = 200, message = "Έως 200 χαρακτήρες") String location
    ) {}

    // ------------------------------------------------------------------ Πολίτης

    /**
     * Εμφανίζει τις αναφορές του συνδεδεμένου πολίτη και τη φόρμα νέας αναφοράς (GET /reports).
     */
    @GetMapping
    public String myReports(Principal principal, Model model) {
        model.addAttribute("pageTitle", "Οι Αναφορές μου");

        if (!model.containsAttribute("reportForm")) {
            model.addAttribute("reportForm", new CreateReportForm(null, "", "", ""));
        }

        try {
            Long citizenId = resolveCurrentUserId(principal);
            model.addAttribute("reports", reportService.getMyReports(citizenId));
        } catch (ForbiddenException | NotFoundException | BusinessRuleException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
        }

        return "reports/list";
    }

    /**
     * Υποβολή νέας αναφοράς με προαιρετική φωτογραφία (POST /reports).
     */
    @PostMapping
    public String submitReport(
            @Valid @ModelAttribute("reportForm") CreateReportForm form,
            BindingResult bindingResult,
            @RequestParam(name = "photo", required = false) MultipartFile photoFile,
            Principal principal,
            RedirectAttributes redirectAttributes,
            Model model
    ) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("pageTitle", "Οι Αναφορές μου");
            model.addAttribute("errorMessage", "Ελέγξτε τα πεδία της αναφοράς.");
            return "reports/list";
        }

        try {
            Long citizenId = resolveCurrentUserId(principal);
            FileUpload uploadedPhoto = toFileUpload(photoFile);

            ProblemReportCommand cmd = new ProblemReportCommand(
                    form.departmentId(),
                    form.title(),
                    form.description(),
                    form.location(),
                    uploadedPhoto
            );

            var created = reportService.submit(citizenId, cmd);
            redirectAttributes.addFlashAttribute(
                    "successMessage",
                    "Η αναφορά #" + created.getId() + " καταχωρήθηκε με επιτυχία."
            );
            return "redirect:/reports";
        } catch (IOException ex) {
            model.addAttribute("pageTitle", "Οι Αναφορές μου");
            model.addAttribute("errorMessage", "Αποτυχία ανάγνωσης του αρχείου φωτογραφίας.");
            return "reports/list";
        } catch (ForbiddenException | NotFoundException | BusinessRuleException ex) {
            model.addAttribute("pageTitle", "Οι Αναφορές μου");
            model.addAttribute("errorMessage", ex.getMessage());
            return "reports/list";
        }
    }

    /**
     * Προβολή λεπτομερειών μιας αναφοράς του πολίτη (GET /reports/{reportId}).
     */
    @GetMapping("/{reportId}")
    public String viewMyReport(
            @PathVariable Long reportId,
            Principal principal,
            RedirectAttributes redirectAttributes,
            Model model
    ) {
        try {
            Long citizenId = resolveCurrentUserId(principal);
            var report = reportService.getMyReport(citizenId, reportId);
            model.addAttribute("pageTitle", "Αναφορά #" + report.getId());
            model.addAttribute("report", report);
            return "reports/details";
        } catch (ForbiddenException | NotFoundException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/reports";
        }
    }

    /**
     * Επιστρέφει τη φωτογραφία μιας αναφοράς αφού ελέγξει δικαιώματα μέσω ReportService.getPhoto.
     */
    @GetMapping("/{reportId}/photo")
    public ResponseEntity<Resource> viewPhoto(
            @PathVariable Long reportId,
            Principal principal
    ) throws IOException {
        Long actorId = resolveCurrentUserId(principal);
        DocumentFile doc = reportService.getPhoto(actorId, reportId);
        Resource resource = new FileSystemResource(doc.path());

        String detectedType = Files.probeContentType(doc.path());
        MediaType mediaType = (detectedType != null)
                ? MediaType.parseMediaType(detectedType)
                : MediaType.APPLICATION_OCTET_STREAM;

        return ResponseEntity.ok()
                .contentType(mediaType)
                .body(resource);
    }

    // ------------------------------------------------------------------ Υπάλληλος

    /**
     * Λίστα αναφορών του τμήματος του υπαλλήλου με προαιρετικό φίλτρο κατάστασης.
     */
    @GetMapping("/department")
    public String departmentReports(
            @RequestParam(required = false) Problemstatus status,
            Principal principal,
            Model model
    ) {
        model.addAttribute("pageTitle", "Αναφορές Τμήματος");
        model.addAttribute("selectedStatus", status);

        try {
            Long employeeId = resolveCurrentUserId(principal);
            model.addAttribute("reports", reportService.listForDepartment(employeeId, status));
        } catch (ForbiddenException | NotFoundException | BusinessRuleException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
        }

        return "reports/department";
    }

    /**
     * Ανάληψη χειρισμού αναφοράς από υπάλληλο (POST /reports/{reportId}/take).
     */
    @PostMapping("/{reportId}/take")
    public String takeReport(
            @PathVariable Long reportId,
            Principal principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Long employeeId = resolveCurrentUserId(principal);
            reportService.take(employeeId, reportId);
            redirectAttributes.addFlashAttribute("successMessage", "Αναλάβατε τον χειρισμό της αναφοράς.");
        } catch (ForbiddenException | NotFoundException | ConflictException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/reports/department";
    }

    /**
     * Σήμανση αναφοράς ως RESOLVED (POST /reports/{reportId}/resolve).
     */
    @PostMapping("/{reportId}/resolve")
    public String resolveReport(
            @PathVariable Long reportId,
            Principal principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Long employeeId = resolveCurrentUserId(principal);
            reportService.resolve(employeeId, reportId);
            redirectAttributes.addFlashAttribute("successMessage", "Η αναφορά σημειώθηκε ως επιλυθείσα.");
        } catch (ForbiddenException | NotFoundException | ConflictException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/reports/department";
    }

    /**
     * Απόρριψη αναφοράς με υποχρεωτική αιτιολογία (POST /reports/{reportId}/reject).
     */
    @PostMapping("/{reportId}/reject")
    public String rejectReport(
            @PathVariable Long reportId,
            @RequestParam(required = false) String reason,
            Principal principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Long employeeId = resolveCurrentUserId(principal);
            reportService.reject(employeeId, reportId, reason);
            redirectAttributes.addFlashAttribute("successMessage", "Η αναφορά απορρίφθηκε.");
        } catch (ForbiddenException | NotFoundException | ConflictException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/reports/department";
    }

    // ------------------------------------------------------------------ Βοηθητικά

    private FileUpload toFileUpload(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            return null;
        }
        return new FileUpload(
                file.getOriginalFilename(),
                file.getContentType(),
                file.getSize(),
                file.getBytes(),
                "\"C:\\Users\\dchat\\Pictures\\Screenshots\\Screenshot 2025-05-02 115324.png\""
        );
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