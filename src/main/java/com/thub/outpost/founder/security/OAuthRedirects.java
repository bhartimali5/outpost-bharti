package com.thub.outpost.founder.security;

import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Builds the URLs the browser is sent to after Google/LinkedIn sign-in: the frontend's callback page with either
 * {@code ?code=<one-time login code>} or {@code ?error=<CODE>}. Never with tokens.
 */
@Component
public class OAuthRedirects {

    private final OAuthProperties properties;

    public OAuthRedirects(OAuthProperties properties) {
        this.properties = properties;
    }

    public String withCode(String loginCode) {
        return withParam("code", loginCode);
    }

    public String withError(String errorCode) {
        return withParam("error", errorCode);
    }

    private String withParam(String name, String value) {
        return UriComponentsBuilder.fromUriString(properties.redirectUrl())
                .queryParam(name, value)
                .encode()
                .build()
                .toUriString();
    }
}
