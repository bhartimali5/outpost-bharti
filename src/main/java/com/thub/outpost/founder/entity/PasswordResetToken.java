package com.thub.outpost.founder.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * A one-time password reset token, valid 1 hour (OP-019). Fields and rules are in {@link OneTimeToken}.
 *
 * <b>Why its own table, not a "type" column on verification_token.</b> With one shared table, every query would need
 * "AND type = 'RESET'"; forgetting it once would let an email-verification link (which signing up hands out to
 * anyone) reset a password. With separate tables that mistake cannot be made: a verification token is simply not
 * found here. The two also have different rules (1 hour versus 24 hours; a reset ends every session). The shared
 * code lives once in OneTimeToken, so the cost is one small class and one migration.
 */
@Entity
@Table(name = "password_reset_token")
public class PasswordResetToken extends OneTimeToken {

    protected PasswordResetToken() {
        // required by JPA
    }

    public PasswordResetToken(Founder founder, String tokenHash, Instant expiresAt) {
        super(founder, tokenHash, expiresAt);
    }
}
