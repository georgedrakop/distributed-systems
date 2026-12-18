package com.hua.mygov.govapp.core.service.features.auth;

import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.EmailDeliveryStatus;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import com.hua.mygov.govapp.core.model.repository.UserRepository;
import com.hua.mygov.govapp.core.service.exception.AuthenticationFailedException;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.RegisterCommand;
import com.hua.mygov.govapp.core.service.model.ServiceResults.RegistrationResult;
import com.hua.mygov.govapp.core.service.model.VerificationCodeIssued;
import com.hua.mygov.govapp.integration.exception.RemoteUnavailableException;
import com.hua.mygov.govapp.integration.ports.EmailVerificationPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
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
    ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    PasswordEncoder encoder = new BCryptPasswordEncoder(4); // γρήγορο για tests
    PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
    Clock clock = Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneId.of("Europe/Athens"));

    AuthService service;
    RegisterCommand cmd = new RegisterCommand("maria", "Maria@Example.com", "password123");

    @BeforeEach
    void setUp() {
        service = new AuthService(users, verifier, encoder, txManager, events, clock);
        when(users.findByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(users.saveAndFlush(any())).thenAnswer(inv -> withId(inv.getArgument(0, User.class), 1));
    }

    @Test
    void register_activeEmail_is409() { // T01
        User existing = user(1, Role.CITIZEN, null);
        when(users.findByEmailIgnoreCase("maria@example.com")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.register(cmd)).isInstanceOf(ConflictException.class);
        verifyNoInteractions(verifier, events);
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
    void register_success_storesPendingQueued_publishesEventInsideTx_doesNotWaitForGmail() { // D5
        when(verifier.isDeliverable(anyString())).thenReturn(true);

        RegistrationResult result = service.register(cmd);

        // Η εγγραφή απαντά χωρίς να περιμένει το Gmail: η αποστολή γίνεται ασύγχρονα μετά το commit
        assertThat(result.delivery()).isEqualTo(EmailDeliveryStatus.QUEUED);
        var inOrder = inOrder(verifier, users, events, txManager);
        inOrder.verify(verifier).isDeliverable("maria@example.com"); // ΕΝΑ GET στο AbstractAPI (Π4)
        inOrder.verify(users).saveAndFlush(argThat(u -> u.getStatus() == UserStatus.PENDING
                && u.getRole() == Role.CITIZEN && u.getVerificationCodeHash() != null
                && u.getEmailDelivery() == EmailDeliveryStatus.QUEUED));
        inOrder.verify(events).publishEvent(argThat((Object e) -> e instanceof VerificationCodeIssued v
                && v.userId() == 1L && v.email().equals("maria@example.com")));
        inOrder.verify(txManager).commit(any()); // το event δημοσιεύεται ΜΕΣΑ στη συναλλαγή
        verify(verifier, times(1)).isDeliverable(anyString());
    }

    @Test
    void register_eventCarriesTheCodeWhoseHashIsStored() {
        when(verifier.isDeliverable(anyString())).thenReturn(true);
        var stored = new java.util.concurrent.atomic.AtomicReference<User>();
        when(users.saveAndFlush(any())).thenAnswer(inv -> {
            User u = withId(inv.getArgument(0, User.class), 1);
            stored.set(u);
            return u;
        });
        var event = org.mockito.ArgumentCaptor.forClass(Object.class);

        service.register(cmd);

        verify(events).publishEvent(event.capture());
        VerificationCodeIssued issued = (VerificationCodeIssued) event.getValue();
        assertThat(encoder.matches(String.valueOf(issued.code()), stored.get().getVerificationCodeHash())).isTrue();
        assertThat(issued.toString()).doesNotContain(String.valueOf(issued.code())); // ο κωδικός δεν μπαίνει σε log
    }

    @Test
    void register_againWithPendingEmail_actsAsResend_notConflict() { // D6a
        User pending = user(1, Role.CITIZEN, null);
        pending.setStatus(UserStatus.PENDING);
        when(users.findByEmailIgnoreCase("maria@example.com")).thenReturn(Optional.of(pending));
        when(users.findByEmailForUpdate("maria@example.com")).thenReturn(Optional.of(pending));
        when(users.save(any())).thenAnswer(inv -> inv.getArgument(0));

        RegistrationResult result = service.register(cmd);

        assertThat(result.delivery()).isEqualTo(EmailDeliveryStatus.QUEUED);
        verify(users, never()).saveAndFlush(any()); // όχι δεύτερος λογαριασμός
        verify(events).publishEvent(any(VerificationCodeIssued.class));
    }

    @Test
    void resend_newCodeInvalidatesOld_underRowLock() { // Π7
        User pending = user(1, Role.CITIZEN, null);
        pending.setStatus(UserStatus.PENDING);
        pending.setVerificationCodeHash(encoder.encode("111111"));
        when(users.findByEmailForUpdate("user1@example.com")).thenReturn(Optional.of(pending));
        when(users.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.resendCode("user1@example.com");

        verify(users).findByEmailForUpdate("user1@example.com");
        assertThat(encoder.matches("111111", pending.getVerificationCodeHash())).isFalse();
        assertThat(pending.getEmailDelivery()).isEqualTo(EmailDeliveryStatus.QUEUED);
    }

    @Test
    void deliveryStatus_onlyForPendingAccounts() {
        User pending = user(1, Role.CITIZEN, null);
        pending.setStatus(UserStatus.PENDING);
        pending.setEmailDelivery(EmailDeliveryStatus.UNCERTAIN);
        when(users.findByEmailIgnoreCase("user1@example.com")).thenReturn(Optional.of(pending));

        assertThat(service.deliveryStatus("User1@example.com")).contains(EmailDeliveryStatus.UNCERTAIN);
        pending.setStatus(UserStatus.ACTIVE);
        assertThat(service.deliveryStatus("user1@example.com")).isEmpty();
    }

    @Test
    void verify_wrongCode_incrementsAttempts_thenBlocksAfterMax() {
        User pending = user(1, Role.CITIZEN, null);
        pending.setStatus(UserStatus.PENDING);
        pending.setVerificationCodeHash(encoder.encode("123456"));
        pending.setVerificationExpiresAt(clock.instant().plusSeconds(600));
        when(users.findByEmailForUpdate(anyString())).thenReturn(Optional.of(pending));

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
        when(users.findByEmailForUpdate(anyString())).thenReturn(Optional.of(pending));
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
