package com.thub.outpost.founder.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

/**
 * Runs when the Google/LinkedIn sign-in itself fails: the founder pressed "Cancel" on the consent screen, the
 * state did not match, the ID token was invalid, the provider was unreachable. Sends the browser back to the
 * frontend with ?error=OAUTH_FAILED. The reason is logged, not shown: it can contain provider details.
 */
@Component
public class OAuthLoginFailureHandler implements AuthenticationFailureHandler {

    private static final Logger log = LoggerFactory.getLogger(OAuthLoginFailureHandler.class);

    private final OAuthRedirects redirects;

    public OAuthLoginFailureHandler(OAuthRedirects redirects) {
        this.redirects = redirects;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException exception) throws IOException {
        log.warn("OAuth sign-in failed: {}", exception.getMessage());
        response.sendRedirect(redirects.withError("OAUTH_FAILED"));
    }
}
