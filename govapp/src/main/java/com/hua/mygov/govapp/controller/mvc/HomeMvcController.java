package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.security.CurrentUserProvider;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Αρχική σελίδα "/" (όπως το HomepageController του OfficeHours).
 * Ο ανώνυμος επισκέπτης βλέπει τον κατάλογο υπηρεσιών. Μετά τη σύνδεση (defaultSuccessUrl "/")
 * ο καθένας πηγαίνει στη σελίδα του ρόλου του.
 */
@Controller
public class HomeMvcController {

    private final CurrentUserProvider currentUserProvider;

    public HomeMvcController(final CurrentUserProvider currentUserProvider) {
        if (currentUserProvider == null) throw new NullPointerException();
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/")
    public String home() {
        return this.currentUserProvider.getCurrentUser()
                .map(user -> switch (user.role()) {
                    case CITIZEN -> "redirect:/requests";
                    case EMPLOYEE -> "redirect:/requests/department";
                    case ADMIN -> "redirect:/admin";
                })
                .orElse("redirect:/catalog");
    }
}
