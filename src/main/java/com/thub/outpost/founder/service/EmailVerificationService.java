package com.thub.outpost.founder.service;

import com.thub.outpost.common.error.ValidationException;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.VerificationToken;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.founder.repository.VerificationTokenRepository;
import com.thub.outpost.founder.security.OpaqueTokens;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Email verification (OP-018): a founder proves they own the address by opening a one-time link.
 *
 * Sending is decoupled: this service saves the token and publishes a {@link VerificationEmailRequested} event;
 * {@link VerificationEmailListener} sends the email after commit, on a background thread.
 */
@Service
@Transactional
public class EmailVerificationService {

    private static final Logger log = LoggerFactory.getLogger(EmailVerificationService.class);

    private final VerificationTokenRepository tokens;
    private final FounderRepository founders;
    private final ApplicationEventPublisher events;
    private final EmailVerificationProperties properties;
    private final Clock clock;

    public EmailVerificationService(VerificationTokenRepository tokens, FounderRepository founders,
            ApplicationEventPublisher events, EmailVerificationProperties properties, Clock clock) {
        this.tokens = tokens;
        this.founders = founders;
        this.events = events;
        this.properties = properties;
        this.clock = clock;
    }

    /** Creates a token valid for 24 hours and asks for the email. Called by sign-up and by resend. */
    public void startFor(Founder founder) {
        String raw = OpaqueTokens.newToken();
        tokens.save(new VerificationToken(founder, OpaqueTokens.sha256Hex(raw),
                clock.instant().plus(properties.tokenTtl())));
        events.publishEvent(new VerificationEmailRequested(founder.getId(), founder.getEmail(), raw));
    }

    /**
     * Valid, unused and unexpired: the founder is verified and the token used. Anything else is the same 400
     * TOKEN_INVALID, so the answer reveals nothing about why.
     */
    public void verify(String rawToken) {
        Instant now = clock.instant();
        VerificationToken token = tokens.findByTokenHash(OpaqueTokens.sha256Hex(rawToken))
                .orElseThrow(EmailVerificationService::invalid);
        if (token.isUsed() || token.isExpiredAt(now)) {
            throw invalid();
        }
        if (tokens.markUsedIfUnused(token.getId(), now) == 0) {
            throw invalid(); // used by a parallel request between our read and this update
        }
        Founder founder = token.getFounder();
        founder.markEmailVerified(); // a managed entity: Hibernate writes the change at commit (dirty checking)
        tokens.markAllUnusedUsedFor(founder.getId(), now);
    }

    /**
     * Sends a new verification email when that makes sense; ALWAYS returns normally, so the endpoint answers 200
     * whether or not the email belongs to an account. Silently does nothing when:
     * <ul>
     *   <li>no account has this email (revealing that would let anyone test which emails are registered);</li>
     *   <li>the account is already verified;</li>
     *   <li>a verification email went to this account less than a minute ago (rate limit). The sign-up email
     *       counts too. Checked in the database, so it holds across restarts and several app instances.</li>
     * </ul>
     */
    public void resend(String email) {
        Optional<Founder> found = founders.findByEmail(Founder.normalizeEmail(email));
        if (found.isEmpty() || found.get().isEmailVerified()) {
            return;
        }
        Founder founder = found.get();
        Instant since = clock.instant().minus(properties.resendInterval());
        if (tokens.existsByFounderIdAndCreatedAtAfter(founder.getId(), since)) {
            log.info("Verification email for founder {} not resent: rate limit", founder.getId());
            return;
        }
        startFor(founder);
    }

    private static ValidationException invalid() {
        return new ValidationException("TOKEN_INVALID", "This verification link is invalid or has expired");
    }
}
