package com.thub.outpost.founder.service;

import com.thub.outpost.common.error.ForbiddenException;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.entity.Role;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.founder.security.OAuthProfile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds or creates the founder for a Google/LinkedIn account (OP-020). The provider is a parameter, so LinkedIn
 * (OP-021) follows exactly the same rules.
 */
@Service
@Transactional
public class OAuthAccountService {

    private final FounderRepository founders;
    private final FounderAccountService accounts;

    public OAuthAccountService(FounderRepository founders, FounderAccountService accounts) {
        this.founders = founders;
        this.accounts = accounts;
    }

    /**
     * <ol>
     *   <li>The provider must vouch for the email (email_verified), otherwise 403: we create accounts with
     *       email_verified = true on the provider's word, so its word must actually be given.</li>
     *   <li>Known provider account (provider + sub already linked): that founder signs in.</li>
     *   <li>Unknown: a new founder, verified, not onboarded, named after the account, with the identity linked.</li>
     * </ol>
     * Matching is by "sub", never by email: an email can change hands, the provider's sub never does.
     *
     * Until OP-022 (account linking): if an email/password account already uses this email, creation fails with
     * 409 EMAIL_TAKEN instead of creating a second account.
     */
    public Founder findOrCreate(IdentityProvider provider, OAuthProfile profile) {
        if (profile.email() == null || profile.email().isBlank() || !profile.emailVerified()) {
            throw new ForbiddenException("PROVIDER_EMAIL_NOT_VERIFIED",
                    "Your " + provider + " account has no verified email address");
        }
        return founders.findByIdentity(provider, profile.subject())
                .orElseGet(() -> create(provider, profile));
    }

    private Founder create(IdentityProvider provider, OAuthProfile profile) {
        Founder founder = new Founder(profile.email(), Role.FOUNDER);
        founder.markEmailVerified(); // the provider verified it
        founder.setFounderName(profile.name()); // a starting point; onboarding can change it
        founder.addIdentity(provider, profile.subject());
        return accounts.create(founder); // 409 EMAIL_TAKEN / IDENTITY_ALREADY_LINKED handled there
    }
}
