package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.service.features.catalog.CatalogService;
import com.hua.mygov.govapp.core.service.model.ServiceResults.ServiceDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * MVC Controller για τον κατάλογο υπηρεσιών / τύπων αιτημάτων (UC-03). Δημόσιες σελίδες (permitAll).
 * Καλεί αποκλειστικά το CatalogService. Το NotFoundException το χειρίζεται το MvcExceptionControllerAdvice (σελίδα 404).
 */
@Controller
@RequestMapping("/catalog")
public class CatalogMvcController {

    private final CatalogService catalogService;

    public CatalogMvcController(final CatalogService catalogService) {
        if (catalogService == null) throw new NullPointerException();
        this.catalogService = catalogService;
    }

    /** Λίστα ενεργών υπηρεσιών, με την 3D μακέτα της πόλης (GET /catalog). */
    @GetMapping
    public String listCatalog(final Model model) {
        model.addAttribute("pageTitle", "Υπηρεσίες");
        model.addAttribute("types", this.catalogService.listActiveTypes());
        return "catalog/list";
    }

    /**
     * Λεπτομέρειες υπηρεσίας: δικαιολογητικά και στοιχεία MITOS
     * (ή ένδειξη προσωρινής μη διαθεσιμότητας χωρίς να σκάει η σελίδα).
     */
    @GetMapping("/{typeId}")
    public String serviceDetails(@PathVariable final Long typeId, final Model model) {
        final ServiceDetails details = this.catalogService.getServiceDetails(typeId);
        model.addAttribute("pageTitle", details.type().getName());
        model.addAttribute("details", details);
        return "catalog/details";
    }
}
