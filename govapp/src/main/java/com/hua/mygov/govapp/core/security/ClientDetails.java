package com.hua.mygov.govapp.core.security;

import java.util.Set;

/**
 * Client details POJO.
 */
public record ClientDetails(
        String id,
        Set<String> roles
) {}
