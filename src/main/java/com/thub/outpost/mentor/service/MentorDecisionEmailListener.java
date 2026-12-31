package com.thub.outpost.mentor.service;

import com.thub.outpost.common.AsyncConfig;
import com.thub.outpost.common.email.EmailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends the applicant an email after an approve or reject decision. Same approach as VerificationEmailListener:
 *
 * <ul>
 *   <li>{@code @TransactionalEventListener(AFTER_COMMIT)}: runs only after the decision has been committed, so the
 *       applicant never gets an email whose database record was rolled back.</li>
 *   <li>{@code @Async(mailExecutor)}: runs on a background mail thread, so the HTTP response does not wait for SMTP.
 *       Failures are logged, not thrown: nobody is waiting for this method any more.</li>
 *   <li>Lives in its own class: Spring Boot 3.5 refuses @TransactionalEventListener on a bean that is itself
 *       @Transactional, unless propagation is REQUIRES_NEW or NOT_SUPPORTED. Separating the listener sidesteps that.</li>
 * </ul>
 */
@Component
public class MentorDecisionEmailListener {

    private final MentorAdminService service;
    private final EmailSender emailSender;

    public MentorDecisionEmailListener(MentorAdminService service, EmailSender emailSender) {
        this.service = service;
        this.emailSender = emailSender;
    }

    @Async(AsyncConfig.MAIL_EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDecision(MentorAdminService.DecisionEvent event) {
        service.sendDecisionEmailExternally(emailSender, event);
    }
}
