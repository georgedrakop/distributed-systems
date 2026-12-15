package com.hua.mygov.govapp.core.security;

import com.hua.mygov.govapp.core.model.entity.Client;
import com.hua.mygov.govapp.core.model.repository.ClientRepository;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Default implementation of {@link ClientDetailsService}.
 */
@Service
public class ClientDetailsServiceImpl implements ClientDetailsService {

    private final ClientRepository clientRepository;

    private final PasswordEncoder encoder;

    public ClientDetailsServiceImpl(final ClientRepository clientRepository, final PasswordEncoder encoder) {
        if (clientRepository == null) throw new NullPointerException();
        if (encoder == null) throw new NullPointerException();
        this.clientRepository = clientRepository;
        this.encoder = encoder;
    }

    @Override
    public Optional<ClientDetails> authenticate(final String id, final String secret) {
        if (id == null) throw new NullPointerException();
        if (id.isBlank()) throw new IllegalArgumentException();
        if (secret == null) throw new NullPointerException();
        if (secret.isBlank()) throw new IllegalArgumentException();

        final Client client = this.clientRepository.findByName(id).orElse(null);
        if (client == null) {
            return Optional.empty(); // client does not exist.
        }

        // Το BCrypt λαμβάνει υπόψη μόνο τα πρώτα 72 bytes.
        if (secret.getBytes(StandardCharsets.UTF_8).length > 72) {
            return Optional.empty();
        }
        if (this.encoder.matches(secret, client.getSecret())) {
            final ClientDetails clientDetails = new ClientDetails(
                    client.getName(),
                    Arrays.stream(client.getRolesCsv().split(","))
                            .map(String::strip)
                            .map(String::toUpperCase)
                            .collect(Collectors.toSet()));
            return Optional.of(clientDetails);
        } else {
            return Optional.empty();
        }
    }
}
