package com.thub.outpost.founder.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * outpost.email-verification.*
 *
 * @param linkBaseUrl    the frontend page the email links to; the raw token is appended to it
 * @param tokenTtl       how long a link works (24 hours)
 * @param resendInterval minimum time between two verification emails to the same address (1 minute)
 */
@ConfigurationProperties("outpost.email-verification")
public record EmailVerificationProperties(String linkBaseUrl, Duration tokenTtl, Duration resendInterval) {
}
