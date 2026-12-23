package com.thub.outpost.founder.security;

import org.springframework.security.oauth2.core.user.OAuth2User;

/**
 * What we take from a Google or LinkedIn account, the same shape for every provider. Both are OpenID Connect
 * providers and use the standard claim names, so one mapping serves both (OP-021 adds LinkedIn with no new code).
 *
 * @param subject       "sub": the provider's permanent id for the person. Unlike the email, it never changes.
 * @param email         "email"
 * @param emailVerified "email_verified": the provider confirms the person controls that inbox
 * @param name          "name": full name, used as the initial founder name (editable in onboarding)
 */
public record OAuthProfile(String subject, String email, boolean emailVerified, String name) {

    public static OAuthProfile from(OAuth2User user) {
        Object verified = user.getAttribute("email_verified");
        return new OAuthProfile(
                user.getAttribute("sub"),
                user.getAttribute("email"),
                // Usually a JSON boolean; some providers send the string "true".
                Boolean.TRUE.equals(verified) || "true".equalsIgnoreCase(String.valueOf(verified)),
                user.getAttribute("name"));
    }
}
