package com.thub.outpost.common.email;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Sends email over SMTP with Spring's JavaMailSender, which spring-boot-starter-mail configures from spring.mail.*.
 * Locally that points at Mailpit (localhost:1025), which catches everything; open http://localhost:8025 to read it.
 *
 * Only created when spring.mail.host is set: the local and prod profiles set it; the test profile does not, so in
 * tests FakeEmailSender is the only EmailSender. In prod, a missing SPRING_MAIL_HOST therefore stops the app at
 * startup (no EmailSender bean), instead of failing later on the first sign-up.
 */
@Component
@ConditionalOnProperty(prefix = "spring.mail", name = "host")
public class SmtpEmailSender implements EmailSender {

    private final JavaMailSender mailSender;
    private final EmailProperties properties;

    public SmtpEmailSender(JavaMailSender mailSender, EmailProperties properties) {
        this.mailSender = mailSender;
        this.properties = properties;
    }

    @Override
    public void send(EmailMessage message) {
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(properties.from());
        mail.setTo(message.to());
        mail.setSubject(message.subject());
        mail.setText(message.body());
        mailSender.send(mail);
    }
}
