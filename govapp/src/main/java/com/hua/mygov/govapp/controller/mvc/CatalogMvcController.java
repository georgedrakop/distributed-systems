package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.service.CatalogService;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.model.ServiceResults.ServiceDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * MVC Controller για τον κατάλογο υπηρεσιών / τύπων αιτημάτων (UC-03).
 * Καλεί αποκλειστικά το CatalogService και δεν αγγίζει απευθείας Repositories ή εξωτερικά ports.
 */
@Controller
@RequestMapping("/catalog")
public class CatalogMvcController {

    private final CatalogService catalogService;

    // Constructor injection του CatalogService
    public CatalogMvcController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    /**
     * Εμφανίζει τη λίστα των ενεργών τύπων αιτημάτων/υπηρεσιών (GET /catalog).
     */
    @GetMapping
    public String listCatalog(Model model) {
        model.addAttribute("pageTitle", "Κατάλογος Υπηρεσιών");
        model.addAttribute("types", catalogService.listActiveTypes());
        return "catalog/list";
    }

    /**
     * Εμφανίζει τις λεπτομέρειες μιας υπηρεσίας, τα δικαιολογητικά της και τα στοιχεία MITOS
     * (ή ένδειξη προσωρινής μη διαθεσιμότητας χωρίς να σκάει η σελίδα).
     */
    @GetMapping("/{typeId}")
    public String serviceDetails(
            @PathVariable Long typeId,
            RedirectAttributes redirectAttributes,
            Model model
    ) {
        try {
            ServiceDetails details = catalogService.getServiceDetails(typeId);
            model.addAttribute("pageTitle", details.type().getName());
            model.addAttribute("details", details);
            return "catalog/details";
        } catch (NotFoundException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/catalog";
        }
    }
}