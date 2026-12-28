package com.thub.outpost.founder.security;

import com.thub.outpost.founder.repository.FounderRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Turns "Authorization: Bearer &lt;access token&gt;" into a signed-in user for the current request.
 *
 * <ol>
 *   <li>No Bearer header: do nothing. The request continues as anonymous; the authorization rules then decide
 *       (public endpoints work, protected ones get 401 from the entry point).</li>
 *   <li>A token: verify it. If it is invalid or expired, also do nothing (anonymous), so a stale token does not
 *       break public endpoints such as login.</li>
 *   <li>A valid token: load the founder it names. If the founder no longer exists, anonymous again. Otherwise put an
 *       {@link AuthenticatedFounder} built from the DATABASE row (current role, not the token's possibly stale
 *       copy) into the SecurityContext.</li>
 * </ol>
 *
 * Deliberately NOT a Spring bean: Spring Boot registers every Filter bean with the servlet container too, which
 * would run it a second time outside the security chain. SecurityConfig creates it and adds it to the chain only.
 */
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final String BEARER = "Bearer ";

    private final TokenService tokens;
    private final FounderRepository founders;

    public JwtAuthFilter(TokenService tokens, FounderRepository founders) {
        this.tokens = tokens;
        this.founders = founders;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            tokens.verify(header.substring(BEARER.length()).trim())
                    .flatMap(claims -> founders.findById(claims.founderId()))
                    .map(AuthenticatedFounder::from)
                    .ifPresent(principal -> signIn(principal, request));
        }
        chain.doFilter(request, response);
    }

    private static void signIn(AuthenticatedFounder principal, HttpServletRequest request) {
        var authentication = UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.authorities());
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
    }
}
