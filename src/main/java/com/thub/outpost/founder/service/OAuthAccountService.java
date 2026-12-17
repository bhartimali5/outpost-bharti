package com.thub.outpost.founder.service;

import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.common.error.ForbiddenException;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.entity.Role;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.founder.security.OAuthProfile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds, links or creates the founder for a Google/LinkedIn account (OP-020, OP-022). The provider is a parameter,
 * so every provider follows exactly the same rules.
 *
 * The spec's hard rule is ONE ACCOUNT PER FOUNDER, however they sign in. So a provider sign-in resolves like this:
 * <pre>
 *   provider email not verified by the provider        -> 403 PROVIDER_EMAIL_NOT_VERIFIED
 *   this provider account (sub) is already linked      -> that founder signs in
 *   a founder with this email exists
 *        and its email is verified                     -> link this provider account to it; it signs in
 *        and its email is NOT verified                 -> 403 EMAIL_UNVERIFIED_LINK
 *        but it already has a login with this provider -> 409 PROVIDER_ALREADY_LINKED
 *   nobody has this email                              -> create a new, verified founder
 * </pre>
 */
@Service
@Transactional
public class OAuthAccountService {

    private static final Logger log = LoggerFactory.getLogger(OAuthAccountService.class);

    private final FounderRepository founders;
    private final FounderAccountService accounts;

    public OAuthAccountService(FounderRepository founders, FounderAccountService accounts) {
        this.founders = founders;
        this.accounts = accounts;
    }

    /**
     * Matching is by "sub" first, never by email alone: an email address can change hands, the provider's sub never
     * does. The email is only used to find the SAME PERSON's existing account, and only when both sides vouch for it
     * (the provider said email_verified, and the existing account's email was verified too).
     */
    public Founder findOrCreate(IdentityProvider provider, OAuthProfile profile) {
        if (profile.email() == null || profile.email().isBlank() || !profile.emailVerified()) {
            throw new ForbiddenException("PROVIDER_EMAIL_NOT_VERIFIED",
                    "Your " + provider + " account has no verified email address");
        }
        return founders.findByIdentity(provider, profile.subject())
                .or(() -> founders.findByEmail(Founder.normalizeEmail(profile.email()))
                        .map(existing -> link(existing, provider, profile)))
                .orElseGet(() -> create(provider, profile));
    }

    /**
     * Why the existing email must be verified (the "pre-hijacking" attack): an attacker signs up by email with the
     * VICTIM's address and a password they know. They cannot verify it, so the account stays unverified. If the
     * victim later signs in with Google and we linked it blindly, the attacker's account would now contain the
     * victim's data, and the attacker still knows its password. Refusing to link to an unverified account stops that.
     */
    private Founder link(Founder existing, IdentityProvider provider, OAuthProfile profile) {
        if (!existing.isEmailVerified()) {
            log.warn("Refused to link {} to founder {}: its email is not verified", provider, existing.getId());
            throw new ForbiddenException("EMAIL_UNVERIFIED_LINK",
                    "An account with this email exists but its email is not verified. Verify it first, "
                            + "then sign in with " + provider + " again");
        }
        // A second Google account with the same email address is not the same login: refuse instead of attaching it.
        if (existing.getIdentities().stream().anyMatch(identity -> identity.getProvider() == provider)) {
            throw new ConflictException("PROVIDER_ALREADY_LINKED",
                    "This account already signs in with a different " + provider + " account");
        }
        accounts.linkIdentity(existing, provider, profile.subject());
        log.info("Linked {} sign-in to existing founder {}", provider, existing.getId());
        return existing;
    }

    private Founder create(IdentityProvider provider, OAuthProfile profile) {
        Founder founder = new Founder(profile.email(), Role.FOUNDER);
        founder.markEmailVerified(); // the provider verified it
        founder.setFounderName(profile.name()); // a starting point; onboarding can change it
        founder.addIdentity(provider, profile.subject());
        return accounts.create(founder); // 409 EMAIL_TAKEN / IDENTITY_ALREADY_LINKED handled there
    }
}
