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

/** The reset email's content and failure handling. No Spring, no threads. */
@ExtendWith(MockitoExtension.class)
class PasswordResetEmailListenerTest {

    private static final PasswordResetProperties PROPERTIES = new PasswordResetProperties(
            "https://outpost.example/reset-password?token=", Duration.ofHours(1), Duration.ofMinutes(1));

    @Mock
    EmailSender emailSender;

    @Test
    void sendsALinkWithTheToken_andSaysItIsSafeToIgnore() {
        new PasswordResetEmailListener(emailSender, PROPERTIES).onPasswordResetEmailRequested(
                new PasswordResetEmailRequested(UUID.randomUUID(), "asha@example.com", "abc-123_XYZ"));

        ArgumentCaptor<EmailMessage> sent = ArgumentCaptor.forClass(EmailMessage.class);
        verify(emailSender).send(sent.capture());
        assertThat(sent.getValue().to()).isEqualTo("asha@example.com");
        assertThat(sent.getValue().subject()).isEqualTo("Reset your Outpost password");
        assertThat(sent.getValue().body())
                .contains("https://outpost.example/reset-password?token=abc-123_XYZ")
                .contains("expires in 60 minutes")
                .contains("your password stays the same");
    }

    @Test
    void aFailingMailServer_isLogged_notThrown() {
        doThrow(new MailSendException("SMTP down")).when(emailSender).send(any());

        assertThatCode(() -> new PasswordResetEmailListener(emailSender, PROPERTIES).onPasswordResetEmailRequested(
                new PasswordResetEmailRequested(UUID.randomUUID(), "asha@example.com", "token")))
                .doesNotThrowAnyException();
    }

    @Test
    void theEventNeverPrintsItsToken() {
        assertThat(new PasswordResetEmailRequested(UUID.randomUUID(), "a@example.com", "secret-token").toString())
                .doesNotContain("secret-token");
    }
}
