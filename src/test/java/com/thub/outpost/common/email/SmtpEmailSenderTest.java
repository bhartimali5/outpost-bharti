package com.thub.outpost.common.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

/** SmtpEmailSender turns an EmailMessage into the mail JavaMailSender sends, with the configured From address. */
@ExtendWith(MockitoExtension.class)
class SmtpEmailSenderTest {

    @Mock
    JavaMailSender mailSender;

    @Test
    void sendsAPlainTextMailFromTheConfiguredAddress() {
        SmtpEmailSender sender = new SmtpEmailSender(mailSender, new EmailProperties("Outpost <no-reply@outpost.local>"));

        sender.send(new EmailMessage("asha@example.com", "Hello", "Body text"));

        ArgumentCaptor<SimpleMailMessage> mail = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(mail.capture());
        assertThat(mail.getValue().getFrom()).isEqualTo("Outpost <no-reply@outpost.local>");
        assertThat(mail.getValue().getTo()).containsExactly("asha@example.com");
        assertThat(mail.getValue().getSubject()).isEqualTo("Hello");
        assertThat(mail.getValue().getText()).isEqualTo("Body text");
    }
}
