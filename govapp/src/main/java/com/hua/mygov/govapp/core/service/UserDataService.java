package com.hua.mygov.govapp.core.service;

import com.hua.mygov.govapp.core.service.dto.PageView;
import com.hua.mygov.govapp.core.service.dto.UserView;

/**
 * Service for managing {@code User} for data analytics / integration purposes.
 */
public interface UserDataService {

    /** Ενεργοί χρήστες (status = ACTIVE, δηλαδή με επιβεβαιωμένο email), ανά σελίδα. */
    PageView<UserView> getActiveUsers(int page, int size);
}
