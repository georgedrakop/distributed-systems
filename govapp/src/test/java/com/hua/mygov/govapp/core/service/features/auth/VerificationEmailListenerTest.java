package com.hua.mygov.govapp.core.service.features.auth;

import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.EmailDeliveryStatus;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import com.hua.mygov.govapp.core.model.repository.UserRepository;
import com.hua.mygov.govapp.core.service.model.VerificationCodeIssued;
import com.hua.mygov.govapp.integration.exception.RemoteUnavailableException;
import com.hua.mygov.govapp.integration.exception.RemoteUncertainException;
import com.hua.mygov.govapp.integration.ports.emailSentPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import static com.hua.mygov.govapp.core.service.TestData.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Ασύγχρονη αποστολή κωδικού (UC-01, D5/D6a). Η μέθοδος deliver καλείται συγχρονικά στα tests. */
class VerificationEmailListenerTest {

    emailSentPort sender = mock(emailSentPort.class);
    UserRepository users = mock(UserRepository.class);
    PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
    Clock clock = Clock.fixed(Instant.parse("2026-12-10T10:00:00Z"), ZoneId.of("Europe/Athens"));

    VerificationEmailListener listener;
    User pending;
    VerificationCodeIssued event;

    @BeforeEach
    void setUp() {
        listener = new VerificationEmailListener(sender, users, encoder, txManager, clock);
        pending = user(1, Role.CITIZEN, null);
        pending.setStatus(UserStatus.PENDING);
        pending.setVerificationCodeHash(encoder.encode("123456"));
        pending.setEmailDelivery(EmailDeliveryStatus.QUEUED);
        event = new VerificationCodeIssued(1L, pending.getEmail(), 123456);
        when(users.findById(1L)).thenReturn(Optional.of(pending));
        when(users.findByEmailForUpdate(pending.getEmail())).thenReturn(Optional.of(pending));
        when(users.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void runsAsyncOnExternalExecutor_onlyAfterCommit() throws Exception {
        var method = VerificationEmailListener.class.getMethod("onCodeIssued", VerificationCodeIssued.class);
        assertThat(method.getAnnotation(Async.class).value()).isEqualTo("externalCallsExecutor");
        assertThat(method.getAnnotation(TransactionalEventListener.class).phase())
                .isEqualTo(TransactionPhase.AFTER_COMMIT);
    }

    @Test
    void gmailOk_recordsSent() {
        assertThat(listener.deliver(event)).isEqualTo(EmailDeliveryStatus.SENT);
        verify(sender).sendEmail(pending.getEmail(), 123456);
        assertThat(pending.getEmailDelivery()).isEqualTo(EmailDeliveryStatus.SENT);
        assertThat(pending.getEmailDeliveryAt()).isEqualTo(clock.instant());
    }

    @Test
    void gmailTimeout_recordsUncertain_noAutomaticRetry() { // T03 / D6a: χαμένη απάντηση
        doThrow(new RemoteUncertainException("timeout", null)).when(sender).sendEmail(anyString(), anyInt());

        assertThat(listener.deliver(event)).isEqualTo(EmailDeliveryStatus.UNCERTAIN);
        verify(sender, times(1)).sendEmail(anyString(), anyInt()); // το POST δεν επαναλαμβάνεται
        assertThat(pending.getEmailDelivery()).isEqualTo(EmailDeliveryStatus.UNCERTAIN);
        assertThat(pending.getStatus()).isEqualTo(UserStatus.PENDING); // ο λογαριασμός μένει
    }

    @Test
    void gmailDown_recordsNotSent() {
        doThrow(new RemoteUnavailableException("503", null)).when(sender).sendEmail(anyString(), anyInt());

        assertThat(listener.deliver(event)).isEqualTo(EmailDeliveryStatus.NOT_SENT);
        assertThat(pending.getEmailDelivery()).isEqualTo(EmailDeliveryStatus.NOT_SENT);
    }

    @Test
    void staleCode_afterResend_isNotSent() { // δεν φτάνει παλιός κωδικός μετά από νεότερο
        pending.setVerificationCodeHash(encoder.encode("999999"));

        assertThat(listener.deliver(event)).isNull();
        verifyNoInteractions(sender);
        assertThat(pending.getEmailDelivery()).isEqualTo(EmailDeliveryStatus.QUEUED);
    }

    @Test
    void alreadyActive_isNotSent() {
        pending.setStatus(UserStatus.ACTIVE);

        assertThat(listener.deliver(event)).isNull();
        verifyNoInteractions(sender);
    }

    @Test
    void resultNotRecorded_ifNewerCodeIssuedDuringSend() {
        // Όσο έτρεχε το POST, ο χρήστης ζήτησε νέο κωδικό: το αποτέλεσμα του παλιού δεν γράφεται
        doAnswer(inv -> {
            pending.setVerificationCodeHash(encoder.encode("999999"));
            pending.setEmailDelivery(EmailDeliveryStatus.QUEUED);
            return null;
        }).when(sender).sendEmail(anyString(), anyInt());

        assertThat(listener.deliver(event)).isEqualTo(EmailDeliveryStatus.SENT);
        assertThat(pending.getEmailDelivery()).isEqualTo(EmailDeliveryStatus.QUEUED);
        verify(users, never()).save(any());
    }
}
