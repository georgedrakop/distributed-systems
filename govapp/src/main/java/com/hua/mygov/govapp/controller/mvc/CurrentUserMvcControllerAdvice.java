package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.security.CurrentUser;
import com.hua.mygov.govapp.core.security.CurrentUserProvider;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.time.Clock;
import java.time.ZoneId;

/**
 * Κοινά δεδομένα για κάθε σελίδα Thymeleaf των MVC controllers (όπως το CurrentUserControllerAdvice του OfficeHours):
 * - me:   ο συνδεδεμένος χρήστης (id, username, role) ή null για ανώνυμους
 * - zone: η ζώνη ώρας του Δήμου (app.zone), για να εμφανίζονται τα Instant της βάσης σε τοπική ώρα:
 *         ${#temporals.format(a.submittedAt.atZone(zone), 'dd/MM/yyyy HH:mm')}
 */
@ControllerAdvice(basePackageClasses = CurrentUserMvcControllerAdvice.class)
public class CurrentUserMvcControllerAdvice {

    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    public CurrentUserMvcControllerAdvice(final CurrentUserProvider currentUserProvider, final Clock clock) {
        if (currentUserProvider == null) throw new NullPointerException();
        if (clock == null) throw new NullPointerException();
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
    }

    @ModelAttribute("me")
    public CurrentUser me() {
        return this.currentUserProvider.getCurrentUser().orElse(null);
    }

    @ModelAttribute("zone")
    public ZoneId zone() {
        return this.clock.getZone();
    }
}
