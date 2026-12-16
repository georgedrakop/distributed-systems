package com.hua.mygov.govapp.core.security;

import com.hua.mygov.govapp.core.model.entity.Client;
import com.hua.mygov.govapp.core.model.repository.ClientRepository;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Δημιουργεί στην εκκίνηση τον integration client από μεταβλητές περιβάλλοντος (όπως στο εργαστήριο).
 * <p>
 * Το secret ΔΕΝ υπάρχει στον κώδικα: έρχεται από το INTEGRATION_CLIENT_SECRET. Αν λείπει, δεν δημιουργείται
 * client και το integration API απλώς δεν δίνει tokens. Αν αλλάξει το secret στο περιβάλλον, ενημερώνεται το hash.
 */
@Component
public class IntegrationClientProvisioner implements ApplicationRunner {

    /** Ο client διαβάζει μόνο (ενεργοί χρήστες, ενεργά αιτήματα). */
    static final String READ_ROLES = "INTEGRATION_READ";

    private final ClientRepository clients;
    private final PasswordEncoder passwords;
    private final String clientId;
    private final String readSecret;

    public IntegrationClientProvisioner(final ClientRepository clients,
                                        final PasswordEncoder passwords,
                                        @Value("${INTEGRATION_CLIENT_ID:client01}") final String clientId,
                                        @Value("${INTEGRATION_CLIENT_SECRET:}") final String readSecret) {
        this.clients = clients;
        this.passwords = passwords;
        this.clientId = clientId;
        this.readSecret = readSecret;
    }

    @Override
    @Transactional
    public void run(final ApplicationArguments arguments) {
        this.provision(this.clientId, this.readSecret, READ_ROLES);
    }

    void provision(final String name, final String secret, final String roles) {
        if (secret == null || secret.isBlank()) {
            return;
        }
        if (secret.length() < 32 || secret.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Invalid integration secret length (32 έως 72 bytes)");
        }
        final Client client = this.clients.findByName(name).orElseGet(() -> new Client(null, name, null, roles));
        if (client.getSecret() == null || !this.passwords.matches(secret, client.getSecret())) {
            client.setSecret(this.passwords.encode(secret));
            this.clients.save(client);
        }
    }
}
