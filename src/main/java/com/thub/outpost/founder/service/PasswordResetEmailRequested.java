package com.thub.outpost.founder.service;

import java.util.UUID;

/**
 * "Send this founder a password reset email", published inside the forgot-password transaction and handled after
 * commit by PasswordResetEmailListener. toString() hides the raw token, so it can never end up in a log line.
 */
public record PasswordResetEmailRequested(UUID founderId, String email, String rawToken) {

    @Override
    public String toString() {
        return "PasswordResetEmailRequested[founderId=" + founderId + ", rawToken=***]";
    }
}
