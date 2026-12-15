package com.thub.outpost.founder.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

/** A one-time email verification token, valid 24 hours (OP-018). Fields and rules are in {@link OneTimeToken}. */
@Entity
@Table(name = "verification_token")
public class VerificationToken extends OneTimeToken {

    protected VerificationToken() {
        // required by JPA
    }

    public VerificationToken(Founder founder, String tokenHash, Instant expiresAt) {
        super(founder, tokenHash, expiresAt);
    }
}
