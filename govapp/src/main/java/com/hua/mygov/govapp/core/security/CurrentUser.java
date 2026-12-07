package com.hua.mygov.govapp.core.security;

import com.hua.mygov.govapp.core.model.enums.Role;

/**
 * @see CurrentUserProvider
 */
public record CurrentUser(long id, String username, Role role) {}