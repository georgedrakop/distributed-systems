package com.hua.mygov.govapp.core.security;

import com.hua.mygov.govapp.core.model.enums.UserStatus;
import com.hua.mygov.govapp.core.model.repository.UserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * Implementation of Spring's {@code UserDetailsService} for providing application users.
 */
@Service
public class ApplicationUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    public ApplicationUserDetailsService(final UserRepository userRepository) {
        if (userRepository == null) throw new NullPointerException();
        this.userRepository = userRepository;
    }

    @Override
    public UserDetails loadUserByUsername(final String username) throws UsernameNotFoundException {
        if (username == null) throw new NullPointerException();
        if (username.isBlank()) throw new IllegalArgumentException();

        return this.userRepository.findByUsername(username.strip())
                .map(user -> new ApplicationUserDetails(
                        user.getId(),
                        user.getUsername(),
                        user.getPassword(), // BCrypt hash
                        user.getRole(),
                        user.getStatus() == UserStatus.ACTIVE)) // PENDING: απορρίπτεται η σύνδεση (DisabledException)
                .orElseThrow(() -> new UsernameNotFoundException("User " + username + " not found"));
    }
}