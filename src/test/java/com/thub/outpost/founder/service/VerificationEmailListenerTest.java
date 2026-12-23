package com.thub.outpost.founder.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import com.thub.outpost.common.email.EmailMessage;
import com.thub.outpost.common.email.EmailSender;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;

/** Unit tests of the verification email itself and of failure handling. No Spring, no threads. */
@ExtendWith(MockitoExtension.class)
class VerificationEmailListenerTest {

    private static final EmailVerificationProperties PROPERTIES = new EmailVerificationProperties(
            "https://outpost.example/verify-email?token=", Duration.ofHours(24), Duration.ofMinutes(1));

    @Mock
    EmailSender emailSender;

    @Test
    void sendsALinkWithTheToken_toTheFoundersAddress() {
        VerificationEmailListener listener = new VerificationEmailListener(emailSender, PROPERTIES);

        listener.onVerificationEmailRequested(new VerificationEmailRequested(UUID.randomUUID(), "asha@example.com", "abc-123_XYZ"));

        ArgumentCaptor<EmailMessage> sent = ArgumentCaptor.forClass(EmailMessage.class);
        verify(emailSender).send(sent.capture());
        assertThat(sent.getValue().to()).isEqualTo("asha@example.com");
        assertThat(sent.getValue().subject()).isEqualTo("Confirm your email for Outpost");
        assertThat(sent.getValue().body())
                .contains("https://outpost.example/verify-email?token=abc-123_XYZ")
                .contains("expires in 24 hours");
    }

    @Test
    void aFailingMailServer_isLogged_notThrown() {
        doThrow(new MailSendException("SMTP down")).when(emailSender).send(any());
        VerificationEmailListener listener = new VerificationEmailListener(emailSender, PROPERTIES);

        assertThatCode(() -> listener.onVerificationEmailRequested(
                new VerificationEmailRequested(UUID.randomUUID(), "asha@example.com", "token")))
                .doesNotThrowAnyException();
    }

    @Test
    void theEventNeverPrintsItsToken() {
        VerificationEmailRequested event = new VerificationEmailRequested(UUID.randomUUID(), "a@example.com", "secret-token");

        assertThat(event.toString()).doesNotContain("secret-token").contains("***");
    }
}
