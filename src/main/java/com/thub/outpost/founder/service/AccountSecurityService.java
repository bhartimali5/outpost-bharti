package com.thub.outpost.founder.service;

import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.common.error.FieldIssue;
import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.common.error.ValidationException;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.repository.FounderRepository;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** How the signed-in founder logs in (OP-024): changing the password and unlinking sign-in methods. */
@Service
@Transactional
public class AccountSecurityService {

    private static final Logger log = LoggerFactory.getLogger(AccountSecurityService.class);

    private final FounderRepository founders;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokens;

    public AccountSecurityService(FounderRepository founders, PasswordEncoder passwordEncoder,
            RefreshTokenService refreshTokens) {
        this.founders = founders;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokens = refreshTokens;
    }

    /**
     * Sets a new password after checking the current one, and ends every session: all refresh tokens are revoked, so
     * a thief holding an old refresh token is locked out. An access token already issued stays valid until it
     * expires (30 minutes): a JWT cannot be cancelled early.
     *
     * @throws ValidationException (400) CURRENT_PASSWORD_INVALID, or the new password is longer than 72 bytes
     * @throws ConflictException   (409) NO_PASSWORD: the account signs in with Google and has no password to change
     */
    public void changePassword(UUID founderId, String currentPassword, String newPassword) {
        PasswordPolicy.requireStorable(newPassword, "newPassword");
        Founder founder = find(founderId);
        if (!founder.hasPassword()) {
            throw new ConflictException("NO_PASSWORD",
                    "This account has no password. Use \"forgot password\" to add one");
        }
        if (PasswordPolicy.isTooLong(currentPassword)
                || !passwordEncoder.matches(currentPassword, founder.getPasswordHash())) {
            throw new ValidationException("CURRENT_PASSWORD_INVALID", "The current password is incorrect",
                    List.of(new FieldIssue("currentPassword", "is incorrect")));
        }
        founder.setPasswordHash(passwordEncoder.encode(newPassword));
        int ended = refreshTokens.revokeAll(founderId);
        log.info("Founder {} changed their password: {} session(s) ended", founderId, ended);
    }

    /**
     * Removes one way of signing in. Refused when it is the last one, or the founder could never log in again.
     * Unlinking EMAIL also deletes the stored password, so email login really stops (logging in with a password and
     * having an EMAIL identity are the same thing: sign-up and reset-password create both together).
     *
     * @throws NotFoundException (404) IDENTITY_NOT_FOUND: that provider is not linked
     * @throws ConflictException (409) LAST_SIGN_IN_METHOD
     */
    public void unlink(UUID founderId, IdentityProvider provider) {
        Founder founder = find(founderId);
        if (founder.getIdentities().stream().noneMatch(identity -> identity.getProvider() == provider)) {
            throw new NotFoundException("Identity", provider);
        }
        if (founder.getIdentities().size() <= 1) {
            throw new ConflictException("LAST_SIGN_IN_METHOD",
                    "This is your only way to sign in. Add another one before removing it");
        }
        founder.removeIdentity(provider);
        if (provider == IdentityProvider.EMAIL) {
            founder.setPasswordHash(null);
        }
        founders.flush(); // orphanRemoval deletes the identity row here
        log.info("Founder {} unlinked {}", founderId, provider);
    }

    private Founder find(UUID founderId) {
        return founders.findById(founderId).orElseThrow(() -> new NotFoundException("Founder", founderId));
    }
}
