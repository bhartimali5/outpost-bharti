package com.thub.outpost.founder.service;

import com.thub.outpost.common.error.ValidationException;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.entity.PasswordResetToken;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.founder.repository.PasswordResetTokenRepository;
import com.thub.outpost.founder.security.OpaqueTokens;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Password reset (OP-019), following the OWASP Forgot Password cheat sheet:
 * <ul>
 *   <li>forgot-password always looks the same from outside, whether or not the email has an account;</li>
 *   <li>the link carries a random single-use token, valid 1 hour, stored only as a hash;</li>
 *   <li>a successful reset ends every session (all refresh tokens revoked).</li>
 * </ul>
 *
 * <b>Founders without a password</b> (signed up with Google or LinkedIn) use this same flow to set one. That is how
 * they add email login to their account: a successful reset also links an EMAIL identity if there was none.
 */
@Service
@Transactional
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

    private final PasswordResetTokenRepository tokens;
    private final FounderRepository founders;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokens;
    private final ApplicationEventPublisher events;
    private final PasswordResetProperties properties;
    private final Clock clock;

    public PasswordResetService(PasswordResetTokenRepository tokens, FounderRepository founders,
            PasswordEncoder passwordEncoder, RefreshTokenService refreshTokens, ApplicationEventPublisher events,
            PasswordResetProperties properties, Clock clock) {
        this.tokens = tokens;
        this.founders = founders;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokens = refreshTokens;
        this.events = events;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Sends a reset link when the email has an account; always returns normally, so the endpoint answers 200 for
     * every address. At most one reset email per account per minute, so the endpoint cannot be used to flood
     * someone's inbox.
     */
    public void requestReset(String email) {
        Optional<Founder> found = founders.findByEmail(Founder.normalizeEmail(email));
        if (found.isEmpty()) {
            return;
        }
        Founder founder = found.get();
        Instant now = clock.instant();
        if (tokens.existsByFounderIdAndCreatedAtAfter(founder.getId(), now.minus(properties.resendInterval()))) {
            log.info("Password reset email for founder {} not sent: rate limit", founder.getId());
            return;
        }
        String raw = OpaqueTokens.newToken();
        tokens.save(new PasswordResetToken(founder, OpaqueTokens.sha256Hex(raw), now.plus(properties.tokenTtl())));
        events.publishEvent(new PasswordResetEmailRequested(founder.getId(), founder.getEmail(), raw));
    }

    /**
     * Sets the new password. Any token problem is the same 400 TOKEN_INVALID.
     *
     * The password is checked BEFORE the token is used up, so a typo in the new password does not burn the link.
     */
    public void reset(String rawToken, String newPassword) {
        PasswordPolicy.requireStorable(newPassword, "newPassword");
        Instant now = clock.instant();
        PasswordResetToken token = tokens.findByTokenHash(OpaqueTokens.sha256Hex(rawToken))
                .orElseThrow(PasswordResetService::invalid);
        if (token.isUsed() || token.isExpiredAt(now)) {
            throw invalid();
        }
        if (tokens.markUsedIfUnused(token.getId(), now) == 0) {
            throw invalid(); // used by a parallel request between our read and this update
        }

        Founder founder = token.getFounder();
        founder.setPasswordHash(passwordEncoder.encode(newPassword));
        // Opening the link proved they own the inbox, which is all that email verification proves too.
        founder.markEmailVerified();
        if (founder.getIdentities().stream().noneMatch(id -> id.getProvider() == IdentityProvider.EMAIL)) {
            founder.addIdentity(IdentityProvider.EMAIL, founder.getEmail()); // a Google-only founder adds email login
        }
        tokens.markAllUnusedUsedFor(founder.getId(), now);
        int ended = refreshTokens.revokeAll(founder.getId());
        log.info("Password reset for founder {}: {} session(s) ended", founder.getId(), ended);
    }

    private static ValidationException invalid() {
        return new ValidationException("TOKEN_INVALID", "This reset link is invalid or has expired");
    }
}
