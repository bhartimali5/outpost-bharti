package com.thub.outpost.founder.service;

import com.thub.outpost.common.AsyncConfig;
import com.thub.outpost.common.email.EmailMessage;
import com.thub.outpost.common.email.EmailSender;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends the password reset email after the token is saved (AFTER_COMMIT), on a mail thread (@Async).
 * Same pattern as VerificationEmailListener; failures are logged, not thrown.
 */
@Component
public class PasswordResetEmailListener {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetEmailListener.class);

    private final EmailSender emailSender;
    private final PasswordResetProperties properties;

    public PasswordResetEmailListener(EmailSender emailSender, PasswordResetProperties properties) {
        this.emailSender = emailSender;
        this.properties = properties;
    }

    @Async(AsyncConfig.MAIL_EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPasswordResetEmailRequested(PasswordResetEmailRequested event) {
        try {
            emailSender.send(messageFor(event));
            log.info("Password reset email sent to founder {}", event.founderId());
        } catch (RuntimeException e) {
            log.error("Could not send the password reset email to founder {}", event.founderId(), e);
        }
    }

    EmailMessage messageFor(PasswordResetEmailRequested event) {
        String link = properties.linkBaseUrl() + URLEncoder.encode(event.rawToken(), StandardCharsets.UTF_8);
        String body = """
                Someone asked to reset the password of your Outpost account.

                To choose a new password, open this link:

                %s

                The link works once and expires in %d minutes.
                If this was not you, ignore this email: your password stays the same.
                """.formatted(link, properties.tokenTtl().toMinutes());
        return new EmailMessage(event.email(), "Reset your Outpost password", body);
    }
}
