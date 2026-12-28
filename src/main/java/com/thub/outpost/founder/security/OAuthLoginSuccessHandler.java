package com.thub.outpost.founder.security;

import com.thub.outpost.common.error.ApiException;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.service.LoginCodeService;
import com.thub.outpost.founder.service.OAuthAccountService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

/**
 * Runs after Spring Security has completed a Google (or LinkedIn) sign-in: the code exchange with the provider,
 * the ID token check (signature, issuer, audience, nonce, expiry) and the user-info call are done. We get the
 * signed-in provider account and decide what it means for Outpost:
 *
 * <ol>
 *   <li>Which provider ("google" registration = GOOGLE). The provider is data, not code, so LinkedIn (OP-021)
 *       needs only a new registration and one entry in {@link #PROVIDERS}.</li>
 *   <li>Find or create the founder (OAuthAccountService).</li>
 *   <li>Redirect the browser to the frontend with a one-time login code, which the frontend exchanges for the
 *       usual token pair. A refusal (unverified email, 409) redirects with ?error=CODE instead: in a browser
 *       redirect there is no API client to read a 403 or 409 body.</li>
 * </ol>
 */
@Component
public class OAuthLoginSuccessHandler implements AuthenticationSuccessHandler {

    private static final Logger log = LoggerFactory.getLogger(OAuthLoginSuccessHandler.class);

    /** Spring's registration id (application.yml) to our identity provider. */
    static final Map<String, IdentityProvider> PROVIDERS = Map.of(
            "google", IdentityProvider.GOOGLE,
            "linkedin", IdentityProvider.LINKEDIN);

    private final OAuthAccountService accounts;
    private final LoginCodeService loginCodes;
    private final OAuthRedirects redirects;

    public OAuthLoginSuccessHandler(OAuthAccountService accounts, LoginCodeService loginCodes,
            OAuthRedirects redirects) {
        this.accounts = accounts;
        this.loginCodes = loginCodes;
        this.redirects = redirects;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
            Authentication authentication) throws IOException {
        String target;
        try {
            OAuth2AuthenticationToken token = (OAuth2AuthenticationToken) authentication;
            IdentityProvider provider = providerOf(token.getAuthorizedClientRegistrationId());
            Founder founder = accounts.findOrCreate(provider, OAuthProfile.from(token.getPrincipal()));
            target = redirects.withCode(loginCodes.issue(founder));
            log.info("{} sign-in for founder {}", provider, founder.getId());
        } catch (ApiException e) {
            log.warn("Sign-in refused: {} ({})", e.getCode(), e.getMessage());
            target = redirects.withError(e.getCode());
        } catch (RuntimeException e) {
            log.error("Sign-in failed unexpectedly", e);
            target = redirects.withError("OAUTH_FAILED");
        }
        endHandshakeSession(request);
        response.sendRedirect(target);
    }

    private static IdentityProvider providerOf(String registrationId) {
        IdentityProvider provider = PROVIDERS.get(registrationId.toLowerCase(Locale.ROOT));
        if (provider == null) {
            throw new IllegalStateException("No identity provider mapped for registration " + registrationId);
        }
        return provider;
    }

    /**
     * Spring keeps the half-finished sign-in (the "state" and "nonce" it sent to Google) in an HTTP session between
     * the redirect to Google and the callback. The API itself is stateless, so that session is ended here.
     */
    private static void endHandshakeSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }
}
