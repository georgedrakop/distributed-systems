package com.hua.mygov.govapp.core.service;

import com.hua.mygov.govapp.core.service.dto.ApplicationView;
import com.hua.mygov.govapp.core.service.dto.PageView;

/**
 * Service for managing {@code Application} for data analytics / integration purposes.
 */
public interface ApplicationDataService {

    /** Ενεργά αιτήματα (status = PENDING, δηλαδή χωρίς απόφαση ακόμα), ανά σελίδα. */
    PageView<ApplicationView> getActiveApplications(int page, int size);
}
