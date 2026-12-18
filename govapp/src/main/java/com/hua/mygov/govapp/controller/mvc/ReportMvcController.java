package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.model.entity.ProblemReport;
import com.hua.mygov.govapp.core.model.enums.Problemstatus;
import com.hua.mygov.govapp.core.security.CurrentUserProvider;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.features.admin.DepartmentAdminService;
import com.hua.mygov.govapp.core.service.features.report.ReportService;
import com.hua.mygov.govapp.core.service.model.FileUpload;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ProblemReportCommand;
import com.hua.mygov.govapp.core.service.model.ServiceResults.DocumentFile;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.core.io.Resource;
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

/**
 * MVC Controller για τις αναφορές προβλημάτων: υποβολή από πολίτη και χειρισμός από υπάλληλο του τμήματος.
 * Καλεί αποκλειστικά services. Ρόλοι με @PreAuthorize, τρέχων χρήστης από το CurrentUserProvider.
 */
@Controller
@RequestMapping("/reports")
public class ReportMvcController {

    private final ReportService reportService;
    private final DepartmentAdminService departmentAdminService;
    private final CurrentUserProvider currentUserProvider;

    public ReportMvcController(final ReportService reportService,
                               final DepartmentAdminService departmentAdminService,
                               final CurrentUserProvider currentUserProvider) {
        if (reportService == null) throw new NullPointerException();
        if (departmentAdminService == null) throw new NullPointerException();
        if (currentUserProvider == null) throw new NullPointerException();
        this.reportService = reportService;
        this.departmentAdminService = departmentAdminService;
        this.currentUserProvider = currentUserProvider;
    }

    public record CreateReportForm(
            @NotNull(message = "Επιλέξτε το αρμόδιο τμήμα") Long departmentId,
            @NotBlank(message = "Γράψτε τι πρόβλημα υπάρχει")
            @Size(max = 200, message = "Έως 200 χαρακτήρες") String title,
            @NotBlank(message = "Η περιγραφή είναι υποχρεωτική")
            @Size(max = 2000, message = "Έως 2000 χαρακτήρες") String description,
            @NotBlank(message = "Γράψτε πού βρίσκεται το πρόβλημα")
            @Size(max = 200, message = "Έως 200 χαρακτήρες") String location
    ) {}

    // ------------------------------------------------------------------ Πολίτης

    @GetMapping
    @PreAuthorize("hasRole('CITIZEN')")
    public String myReports(final Model model) {
        final long citizenId = this.currentUserProvider.requiredCitizenId();
        if (!model.containsAttribute("reportForm")) {
            model.addAttribute("reportForm", new CreateReportForm(null, "", "", ""));
        }
        this.populateCitizenPage(model, citizenId);
        return "reports/list";
    }

    @PostMapping
    @PreAuthorize("hasRole('CITIZEN')")
    public String submitReport(@Valid @ModelAttribute("reportForm") final CreateReportForm form,
                               final BindingResult bindingResult,
                               @RequestParam(name = "photo", required = false) final MultipartFile photo,
                               final RedirectAttributes redirect,
                               final Model model) {
        final long citizenId = this.currentUserProvider.requiredCitizenId();
        if (bindingResult.hasErrors()) {
            model.addAttribute("errorMessage", "Ελέγξτε τα πεδία της αναφοράς.");
            this.populateCitizenPage(model, citizenId);
            return "reports/list";
        }
        try {
            // Η φωτογραφία δεν αντιστοιχεί σε δικαιολογητικό, άρα documentType = null
            final FileUpload uploadedPhoto = WebFiles.toUpload(photo, null);
            final ProblemReport created = this.reportService.submit(citizenId, new ProblemReportCommand(
                    form.departmentId(), form.title(), form.description(), form.location(), uploadedPhoto));
            redirect.addFlashAttribute("successMessage", "Η αναφορά «" + created.getTitle() + "» καταχωρίστηκε.");
            return "redirect:/reports/" + created.getId();
        } catch (BusinessRuleException | NotFoundException e) {
            model.addAttribute("errorMessage", e.getMessage());
            this.populateCitizenPage(model, citizenId);
            return "reports/list";
        }
    }

    @GetMapping("/{reportId}")
    @PreAuthorize("hasRole('CITIZEN')")
    public String viewMyReport(@PathVariable final Long reportId, final Model model) {
        final long citizenId = this.currentUserProvider.requiredCitizenId();
        final ProblemReport report = this.reportService.getMyReport(citizenId, reportId);
        model.addAttribute("pageTitle", report.getTitle());
        model.addAttribute("report", report);
        return "reports/details";
    }

    /** Φωτογραφία αναφοράς: τη βλέπουν ο πολίτης που την υπέβαλε και οι υπάλληλοι του τμήματος (έλεγχος στο service). */
    @GetMapping("/{reportId}/photo")
    @PreAuthorize("hasAnyRole('CITIZEN','EMPLOYEE')")
    public ResponseEntity<Resource> viewPhoto(@PathVariable final Long reportId) {
        final long actorId = this.currentUserProvider.requireCurrentUser().id();
        final DocumentFile photo = this.reportService.getPhoto(actorId, reportId);
        final String name = photo.path().getFileName().toString();
        return WebFiles.download(photo, name, null);
    }

    // ------------------------------------------------------------------ Υπάλληλος

    @GetMapping("/department")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public String departmentReports(@RequestParam(required = false) final Problemstatus status, final Model model) {
        final long employeeId = this.currentUserProvider.requiredEmployeeId();
        model.addAttribute("pageTitle", "Αναφορές τμήματος");
        model.addAttribute("selectedStatus", status);
        model.addAttribute("reports", this.reportService.listForDepartment(employeeId, status));
        return "reports/department";
    }

    @PostMapping("/{reportId}/take")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public String takeReport(@PathVariable final Long reportId, final HttpServletRequest request,
                             final RedirectAttributes redirect) {
        final long employeeId = this.currentUserProvider.requiredEmployeeId();
        this.reportService.take(employeeId, reportId);
        redirect.addFlashAttribute("successMessage", "Αναλάβατε την αναφορά.");
        return Redirects.back(request, "/reports/department");
    }

    @PostMapping("/{reportId}/resolve")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public String resolveReport(@PathVariable final Long reportId, final HttpServletRequest request,
                                final RedirectAttributes redirect) {
        final long employeeId = this.currentUserProvider.requiredEmployeeId();
        this.reportService.resolve(employeeId, reportId);
        redirect.addFlashAttribute("successMessage", "Η αναφορά σημειώθηκε ως επιλυμένη.");
        return Redirects.back(request, "/reports/department");
    }

    @PostMapping("/{reportId}/reject")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public String rejectReport(@PathVariable final Long reportId,
                               @RequestParam(required = false) final String reason,
                               final HttpServletRequest request,
                               final RedirectAttributes redirect) {
        final long employeeId = this.currentUserProvider.requiredEmployeeId();
        this.reportService.reject(employeeId, reportId, reason);
        redirect.addFlashAttribute("successMessage", "Η αναφορά απορρίφθηκε.");
        return Redirects.back(request, "/reports/department");
    }

    // ------------------------------------------------------------------ Βοηθητικά

    private void populateCitizenPage(final Model model, final long citizenId) {
        model.addAttribute("pageTitle", "Αναφορές προβλημάτων");
        model.addAttribute("reports", this.reportService.getMyReports(citizenId));
        model.addAttribute("departments", this.departmentAdminService.listDepartments());
    }
}
