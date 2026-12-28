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
 * Sends the verification email, in the background and only once the data is safely saved.
 *
 * <ul>
 *   <li><b>{@code @TransactionalEventListener(AFTER_COMMIT)}</b>: runs only after the transaction that published the
 *       event has committed. If sign-up fails and rolls back, no email goes out for a token that does not exist.</li>
 *   <li><b>{@code @Async(mailExecutor)}</b>: runs on a mail thread, so the HTTP response does not wait for SMTP.</li>
 *   <li><b>Failures are logged, not thrown</b>: nobody is waiting for this method any more. The founder can ask for
 *       a new email with resend-verification.</li>
 * </ul>
 */
@Component
public class VerificationEmailListener {

    private static final Logger log = LoggerFactory.getLogger(VerificationEmailListener.class);

    private final EmailSender emailSender;
    private final EmailVerificationProperties properties;

    public VerificationEmailListener(EmailSender emailSender, EmailVerificationProperties properties) {
        this.emailSender = emailSender;
        this.properties = properties;
    }

    @Async(AsyncConfig.MAIL_EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onVerificationEmailRequested(VerificationEmailRequested event) {
        try {
            emailSender.send(messageFor(event));
            log.info("Verification email sent to founder {}", event.founderId());
        } catch (RuntimeException e) {
            log.error("Could not send the verification email to founder {}", event.founderId(), e);
        }
    }

    EmailMessage messageFor(VerificationEmailRequested event) {
        String link = properties.linkBaseUrl() + URLEncoder.encode(event.rawToken(), StandardCharsets.UTF_8);
        long hours = properties.tokenTtl().toHours();
        String body = """
                Welcome to Outpost!

                Please confirm your email address by opening this link:

                %s

                The link works once and expires in %d hours. If you did not sign up for Outpost, ignore this email.
                """.formatted(link, hours);
        return new EmailMessage(event.email(), "Confirm your email for Outpost", body);
    }
}
