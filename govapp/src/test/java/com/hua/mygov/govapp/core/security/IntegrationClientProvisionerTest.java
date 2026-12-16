package com.hua.mygov.govapp.core.security;

import com.hua.mygov.govapp.core.model.entity.Client;
import com.hua.mygov.govapp.core.model.repository.ClientRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Ο integration client δημιουργείται από μεταβλητή περιβάλλοντος, με το secret μόνο ως hash. */
class IntegrationClientProvisionerTest {

    static final String SECRET = "integration-secret-0123456789-abcdef";

    PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    ClientRepository clients = mock(ClientRepository.class);

    private IntegrationClientProvisioner provisioner(String secret) {
        return new IntegrationClientProvisioner(clients, encoder, "client01", secret);
    }

    @Test
    void blankSecret_createsNothing() {
        provisioner("").run(null);

        verify(clients, never()).save(any());
    }

    @Test
    void shortSecret_failsAtStartup() {
        assertThatThrownBy(() -> provisioner("too-short").run(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void newClient_isSavedWithHashedSecretAndReadRole() {
        when(clients.findByName("client01")).thenReturn(Optional.empty());

        provisioner(SECRET).run(null);

        ArgumentCaptor<Client> saved = ArgumentCaptor.forClass(Client.class);
        verify(clients).save(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("client01");
        assertThat(saved.getValue().getRolesCsv()).isEqualTo("INTEGRATION_READ");
        assertThat(saved.getValue().getSecret()).isNotEqualTo(SECRET);       // όχι καθαρό κείμενο
        assertThat(encoder.matches(SECRET, saved.getValue().getSecret())).isTrue();
    }

    @Test
    void sameSecretOnRestart_isNotRewritten() {
        when(clients.findByName("client01"))
                .thenReturn(Optional.of(new Client(1L, "client01", encoder.encode(SECRET), "INTEGRATION_READ")));

        provisioner(SECRET).run(null);

        verify(clients, never()).save(any());
    }
}
