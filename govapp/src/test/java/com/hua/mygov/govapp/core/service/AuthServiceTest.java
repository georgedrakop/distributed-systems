package com.hua.mygov.govapp.core.service;

import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import com.hua.mygov.govapp.core.model.repository.UserRepository;
import com.hua.mygov.govapp.core.service.exception.AuthenticationFailedException;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.RegisterCommand;
import com.hua.mygov.govapp.core.service.model.ServiceResults.EmailDelivery;
import com.hua.mygov.govapp.core.service.model.ServiceResults.RegistrationResult;
import com.hua.mygov.govapp.integration.exception.RemoteUnavailableException;
import com.hua.mygov.govapp.integration.exception.RemoteUncertainException;
import com.hua.mygov.govapp.integration.ports.EmailVerificationPort;
import com.hua.mygov.govapp.integration.ports.emailSentPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import static com.hua.mygov.govapp.core.service.TestData.user;
import static com.hua.mygov.govapp.core.service.TestData.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuthServiceTest {

    UserRepository users = mock(UserRepository.class);
    EmailVerificationPort verifier = mock(EmailVerificationPort.class);
    emailSentPort sender = mock(emailSentPort.class);
    PasswordEncoder encoder = new BCryptPasswordEncoder(4); // γρήγορο για tests
    PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
    Clock clock = Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneId.of("Europe/Athens"));

    AuthService service;
    RegisterCommand cmd = new RegisterCommand("maria", "Maria@Example.com", "password123");

    @BeforeEach
    void setUp() {
        service = new AuthService(users, verifier, sender, encoder, txManager, clock);
        when(users.findByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(users.saveAndFlush(any())).thenAnswer(inv -> withId(inv.getArgument(0, User.class), 1));
    }

    @Test
    void register_activeEmail_is409() { // T01
        User existing = user(1, Role.CITIZEN, null);
        when(users.findByEmailIgnoreCase("maria@example.com")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.register(cmd)).isInstanceOf(ConflictException.class);
        verifyNoInteractions(verifier, sender);
    }

    @Test
    void register_undeliverableEmail_is400_andNoAccount() { // T02
        when(verifier.isDeliverable("maria@example.com")).thenReturn(false);

        assertThatThrownBy(() -> service.register(cmd)).isInstanceOf(BusinessRuleException.class);
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void register_abstractApiDown_propagates503_andNoAccount() { // D6b
        when(verifier.isDeliverable(anyString())).thenThrow(new RemoteUnavailableException("down", null));

        assertThatThrownBy(() -> service.register(cmd)).isInstanceOf(RemoteUnavailableException.class);
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void register_success_storesPendingWithHashedCode_andSendsAfterCommit() { // D5
        when(verifier.isDeliverable(anyString())).thenReturn(true);

        RegistrationResult result = service.register(cmd);

        assertThat(result.delivery()).isEqualTo(EmailDelivery.SENT);
        var inOrder = inOrder(verifier, users, txManager, sender);
        inOrder.verify(verifier).isDeliverable("maria@example.com");
        inOrder.verify(users).saveAndFlush(argThat(u -> u.getStatus() == UserStatus.PENDING
                && u.getRole() == Role.CITIZEN && u.getVerificationCodeHash() != null));
        inOrder.verify(txManager).commit(any());
        inOrder.verify(sender).sendEmail(eq("maria@example.com"), anyInt());
    }

    @Test
    void register_gmailTimeout_isUncertain_accountKept_noAutomaticRetry() { // T03 / D6a
        when(verifier.isDeliverable(anyString())).thenReturn(true);
        doThrow(new RemoteUncertainException("timeout", null)).when(sender).sendEmail(anyString(), anyInt());

        RegistrationResult result = service.register(cmd);

        assertThat(result.delivery()).isEqualTo(EmailDelivery.UNCERTAIN);
        verify(users).saveAndFlush(any());
        verify(sender, times(1)).sendEmail(anyString(), anyInt()); // καμία αυτόματη επανάληψη του POST
    }

    @Test
    void register_againWithPendingEmail_actsAsResend_notConflict() { // D6a
        User pending = user(1, Role.CITIZEN, null);
        pending.setStatus(UserStatus.PENDING);
        when(users.findByEmailIgnoreCase("maria@example.com")).thenReturn(Optional.of(pending));
        when(users.save(any())).thenAnswer(inv -> inv.getArgument(0));

        RegistrationResult result = service.register(cmd);

        assertThat(result.delivery()).isEqualTo(EmailDelivery.SENT);
        verify(users, never()).saveAndFlush(any()); // όχι δεύτερος λογαριασμός
    }

    @Test
    void verify_wrongCode_incrementsAttempts_thenBlocksAfterMax() {
        User pending = user(1, Role.CITIZEN, null);
        pending.setStatus(UserStatus.PENDING);
        pending.setVerificationCodeHash(encoder.encode("123456"));
        pending.setVerificationExpiresAt(clock.instant().plusSeconds(600));
        when(users.findByEmailIgnoreCase(anyString())).thenReturn(Optional.of(pending));

        for (int i = 0; i < AuthService.MAX_ATTEMPTS; i++) {
            assertThatThrownBy(() -> service.verify("user1@example.com", "000000"))
                    .isInstanceOf(BusinessRuleException.class);
        }
        assertThat(pending.getVerificationAttempts()).isEqualTo(AuthService.MAX_ATTEMPTS);
        // ακόμη και ο σωστός κωδικός απορρίπτεται πλέον
        assertThatThrownBy(() -> service.verify("user1@example.com", "123456"))
                .isInstanceOf(BusinessRuleException.class);
        assertThat(pending.getStatus()).isEqualTo(UserStatus.PENDING);
    }

    @Test
    void verify_correctCode_activates() {
        User pending = user(1, Role.CITIZEN, null);
        pending.setStatus(UserStatus.PENDING);
        pending.setVerificationCodeHash(encoder.encode("123456"));
        pending.setVerificationExpiresAt(clock.instant().plusSeconds(600));
        when(users.findByEmailIgnoreCase(anyString())).thenReturn(Optional.of(pending));
        when(users.save(any())).thenAnswer(inv -> inv.getArgument(0));

        User u = service.verify("user1@example.com", "123456");

        assertThat(u.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(u.getVerificationCodeHash()).isNull();
    }

    @Test
    void authenticate_wrongPasswordAndUnknownUser_sameError() { // T04
        User u = user(1, Role.CITIZEN, null);
        u.setPassword(encoder.encode("rightpassword"));
        when(users.findByUsernameOrEmail(eq("user1"), anyString())).thenReturn(Optional.of(u));
        when(users.findByUsernameOrEmail(eq("nobody"), anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.authenticate("user1", "wrong"))
                .isInstanceOf(AuthenticationFailedException.class)
                .hasMessage(AuthenticationFailedException.MESSAGE);
        assertThatThrownBy(() -> service.authenticate("nobody", "x"))
                .isInstanceOf(AuthenticationFailedException.class)
                .hasMessage(AuthenticationFailedException.MESSAGE);
        assertThat(service.authenticate("user1", "rightpassword")).isSameAs(u);
    }
}
