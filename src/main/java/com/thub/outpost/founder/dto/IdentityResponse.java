package com.thub.outpost.founder.dto;

import com.thub.outpost.founder.entity.FounderIdentity;
import com.thub.outpost.founder.entity.IdentityProvider;
import java.time.Instant;

/**
 * One way the signed-in founder can sign in. Deliberately has no provider subject (Google's "sub"): the founder does
 * not need it, and it identifies them to the provider.
 *
 * @param provider EMAIL, GOOGLE or LINKEDIN
 * @param linkedAt when this sign-in method was added to the account
 */
public record IdentityResponse(IdentityProvider provider, Instant linkedAt) {

    public static IdentityResponse from(FounderIdentity identity) {
        return new IdentityResponse(identity.getProvider(), identity.getLinkedAt());
    }
}
