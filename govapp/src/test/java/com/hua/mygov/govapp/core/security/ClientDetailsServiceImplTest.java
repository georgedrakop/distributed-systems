package com.hua.mygov.govapp.core.security;

import com.hua.mygov.govapp.core.model.entity.Client;
import com.hua.mygov.govapp.core.model.repository.ClientRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Integration API: έλεγχος clientId/clientSecret πριν εκδοθεί token. */
class ClientDetailsServiceImplTest {

    static final String SECRET = "integration-secret-0123456789-abcdef";

    PasswordEncoder encoder = new BCryptPasswordEncoder(4); // μικρό cost: γρήγορο test
    ClientRepository clients = mock(ClientRepository.class);
    ClientDetailsServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ClientDetailsServiceImpl(clients, encoder);
        when(clients.findByName("client01"))
                .thenReturn(Optional.of(new Client(1L, "client01", encoder.encode(SECRET), "INTEGRATION_READ")));
        when(clients.findByName("unknown")).thenReturn(Optional.empty());
    }

    @Test
    void correctSecret_returnsRoles() {
        Optional<ClientDetails> details = service.authenticate("client01", SECRET);

        assertThat(details).isPresent();
        assertThat(details.get().id()).isEqualTo("client01");
        assertThat(details.get().roles()).containsExactly("INTEGRATION_READ");
    }

    @Test
    void wrongSecret_isEmpty() {
        assertThat(service.authenticate("client01", SECRET + "x")).isEmpty();
    }

    @Test
    void unknownClient_isEmpty() {
        assertThat(service.authenticate("unknown", SECRET)).isEmpty();
    }

    @Test
    void secretLongerThan72Bytes_isEmpty() { // το BCrypt αγνοεί ό,τι υπάρχει μετά τα 72 bytes
        assertThat(service.authenticate("client01", SECRET + "y".repeat(80))).isEmpty();
    }
}
