package com.thub.outpost.founder.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * A one-time code handed to the frontend after Google/LinkedIn sign-in, exchanged for the token pair (OP-020).
 * Valid 1 minute, single use, stored hashed. Fields and rules are in {@link OneTimeToken}.
 */
@Entity
@Table(name = "oauth_login_code")
public class LoginCode extends OneTimeToken {

    protected LoginCode() {
        // required by JPA
    }

    public LoginCode(Founder founder, String tokenHash, Instant expiresAt) {
        super(founder, tokenHash, expiresAt);
    }
}
