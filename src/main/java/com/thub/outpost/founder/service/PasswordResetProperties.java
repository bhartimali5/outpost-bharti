package com.thub.outpost.founder.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * outpost.password-reset.*
 *
 * @param linkBaseUrl    the frontend page the email links to; the raw token is appended to it
 * @param tokenTtl       how long a reset link works (1 hour)
 * @param resendInterval minimum time between two reset emails to the same account (1 minute)
 */
@ConfigurationProperties("outpost.password-reset")
public record PasswordResetProperties(String linkBaseUrl, Duration tokenTtl, Duration resendInterval) {
}
