package com.thub.outpost.founder.service;

import java.util.UUID;

/**
 * An application event: "send this founder a verification email". Published inside the sign-up or resend
 * transaction; VerificationEmailListener sends the email after that transaction has committed.
 *
 * It carries the raw token (needed for the link) only in memory. toString() hides it, so it can never end up in a
 * log line by accident.
 */
public record VerificationEmailRequested(UUID founderId, String email, String rawToken) {

    @Override
    public String toString() {
        return "VerificationEmailRequested[founderId=" + founderId + ", rawToken=***]";
    }
}
