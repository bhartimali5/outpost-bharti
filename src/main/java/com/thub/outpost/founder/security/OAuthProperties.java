package com.thub.outpost.founder.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * outpost.oauth.* (Google/LinkedIn sign-in). The provider credentials themselves are Spring's own
 * spring.security.oauth2.client.registration.* properties, from GOOGLE_CLIENT_ID / GOOGLE_CLIENT_SECRET.
 *
 * @param redirectUrl  the frontend page the browser is sent to after sign-in, with ?code=... or ?error=...
 * @param loginCodeTtl how long the one-time login code works (1 minute)
 */
@ConfigurationProperties("outpost.oauth")
public record OAuthProperties(String redirectUrl, Duration loginCodeTtl) {
}
