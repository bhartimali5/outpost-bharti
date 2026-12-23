package com.thub.outpost.support;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;

/**
 * A fake Google (or LinkedIn) sign-in: the object Spring Security hands to our success handler after it has done
 * the real work with the provider (code exchange, ID token check, user info). Building it directly lets tests run
 * the rest of the flow without Google, without network and without real credentials.
 *
 * <pre>
 * OAuth2AuthenticationToken login = FakeOAuthLogins.google("google-sub-1", "asha@gmail.com", true, "Asha Rao");
 * </pre>
 */
public final class FakeOAuthLogins {

    private FakeOAuthLogins() {
    }

    public static OAuth2AuthenticationToken google(String sub, String email, Object emailVerified, String name) {
        return login("google", sub, email, emailVerified, name);
    }

    public static OAuth2AuthenticationToken login(String registrationId, String sub, String email,
            Object emailVerified, String name) {
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("sub", sub);
        claims.put("iss", "https://accounts.google.com");
        if (email != null) {
            claims.put("email", email);
        }
        if (emailVerified != null) {
            claims.put("email_verified", emailVerified);
        }
        if (name != null) {
            claims.put("name", name);
        }
        Instant now = Instant.now();
        OidcIdToken idToken = new OidcIdToken("fake-id-token", now, now.plusSeconds(3600), claims);
        DefaultOidcUser user = new DefaultOidcUser(AuthorityUtils.createAuthorityList("OIDC_USER"), idToken);
        return new OAuth2AuthenticationToken(user, user.getAuthorities(), registrationId);
    }
}
