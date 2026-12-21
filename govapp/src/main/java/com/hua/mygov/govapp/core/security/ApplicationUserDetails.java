package com.hua.mygov.govapp.core.security;

import com.hua.mygov.govapp.core.model.enums.Role;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.Collections;

/**
 * Immutable view implementing Spring's {@link UserDetails} for representing a user in runtime.
 */
@SuppressWarnings("RedundantMethodOverride")
public final class ApplicationUserDetails implements UserDetails {

    // Το αντικείμενο αποθηκεύεται σειριοποιημένο στη συνεδρία (Spring Session JDBC):
    // σταθερή έκδοση, ώστε οι αποθηκευμένες συνεδρίες να διαβάζονται και μετά από αλλαγές στην κλάση.
    private static final long serialVersionUID = 1L;

    private final long userId;
    private final String username;
    private final String passwordHash;
    private final Role role;
    private final boolean enabled;

    public ApplicationUserDetails(final long userId,
                                  final String username,
                                  final String passwordHash,
                                  final Role role) {
        this(userId, username, passwordHash, role, true);
    }

    /**
     * @param enabled false για λογαριασμό που δεν έχει επιβεβαιώσει το email (PENDING): η Spring Security
     *                απορρίπτει τη σύνδεση (DisabledException) αντί να τον αφήσει να μπει και να δει 403.
     */
    public ApplicationUserDetails(final long userId,
                                  final String username,
                                  final String passwordHash,
                                  final Role role,
                                  final boolean enabled) {
        if (userId <= 0) throw new IllegalArgumentException();
        if (username == null) throw new NullPointerException();
        if (username.isBlank()) throw new IllegalArgumentException();
        if (passwordHash == null) throw new NullPointerException();
        if (passwordHash.isBlank()) throw new IllegalArgumentException();
        if (role == null) throw new NullPointerException();
        this.userId = userId;
        this.username = username;
        this.passwordHash = passwordHash;
        this.role = role;
        this.enabled = enabled;
    }

    public long userId() {
        return this.userId;
    }

    public Role role() {
        return this.role;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        final String authority;
        if (this.role == Role.CITIZEN) authority = "ROLE_CITIZEN";
        else if (this.role == Role.EMPLOYEE) authority = "ROLE_EMPLOYEE";
        else if (this.role == Role.ADMIN) authority = "ROLE_ADMIN";
        else throw new RuntimeException("Invalid role: " + this.role);
        return Collections.singletonList(new SimpleGrantedAuthority(authority));
    }

    @Override
    public String getPassword() {
        return this.passwordHash;
    }

    @Override
    public String getUsername() {
        return this.username;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return this.enabled;
    }
}