package com.hua.mygov.govapp.core.service.fixture;

import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import com.hua.mygov.govapp.core.model.repository.UserRepository;

import jakarta.annotation.PostConstruct;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Locale;

/**
 * Ο πρώτος Admin, ώστε να μπορούν να δημιουργηθούν υπάλληλοι από το UI.
 * Σε αντίθεση με τα υπόλοιπα fixtures, ο κωδικός ΔΕΝ είναι γραμμένος στον κώδικα: η βάση είναι στο Render
 * και το repository δημόσιο, άρα ο κωδικός έρχεται από τη μεταβλητή περιβάλλοντος {@code ADMIN_PASSWORD}.
 * Χωρίς αυτήν ο Admin δεν δημιουργείται.
 */
@Component
public final class AdminFixture {

    private static final Logger LOGGER = LoggerFactory.getLogger(AdminFixture.class);
    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final String USERNAME = "admin";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final String password;
    private final String email;

    public AdminFixture(final UserRepository userRepository,
                        final PasswordEncoder passwordEncoder,
                        final Clock clock,
                        @Value("${ADMIN_PASSWORD:}") final String password,
                        @Value("${ADMIN_EMAIL:admin@mycitygov.example}") final String email) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.password = password;
        this.email = email.trim().toLowerCase(Locale.ROOT);
    }

    @PostConstruct
    public void run() {
        if (this.userRepository.existsByUsername(USERNAME) || this.userRepository.existsByEmail(this.email)) {
            return;
        }
        if (this.password == null || this.password.length() < MIN_PASSWORD_LENGTH) {
            LOGGER.warn("Admin not created: set ADMIN_PASSWORD (at least {} characters)", MIN_PASSWORD_LENGTH);
            return;
        }
        final User admin = new User();
        admin.setUsername(USERNAME);
        admin.setEmail(this.email);
        admin.setPassword(this.passwordEncoder.encode(this.password));
        admin.setRole(Role.ADMIN);
        admin.setStatus(UserStatus.ACTIVE);
        admin.setCreatedAt(this.clock.instant());
        this.userRepository.save(admin);
        LOGGER.info("1 admin created ({})", this.email);
    }
}
