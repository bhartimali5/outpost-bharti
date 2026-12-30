package com.thub.outpost.founder.security;

import com.thub.outpost.common.security.JsonSecurityErrorHandler;
import com.thub.outpost.founder.entity.Role;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The incomplete-profile gate (OP-023): a signed-in FOUNDER who has not finished onboarding can do almost nothing
 * until they have. Every other request gets 403 ONBOARDING_REQUIRED.
 *
 * <b>Filter, not interceptor.</b> A HandlerInterceptor runs inside Spring MVC, only for URLs that map to a
 * controller method, and reports problems as controller exceptions. This filter runs in the security chain,
 * right after JwtAuthFilter has put the user in the SecurityContext, so:
 * <ul>
 *   <li>one rule covers every URL, including ones MVC does not know;</li>
 *   <li>it needs no database query: AuthenticatedFounder already carries {@code onboarded}, read from the founder
 *       row JwtAuthFilter loaded for this request. After onboarding, the very next request is let through, with
 *       the same access token;</li>
 *   <li>its 403 is written by the same JsonSecurityErrorHandler as every other security error.</li>
 * </ul>
 * The cost is that it has to know which URLs are exempt, listed below.
 *
 * Not a Spring bean, for the same reason as JwtAuthFilter: SecurityConfig adds it to the security chain only.
 *
 * Never gated: ADMIN accounts, anonymous requests (the authorization rules handle those), and the
 * {@link #EXEMPT} URLs. The path is compared as sent; Spring Security's StrictHttpFirewall has already rejected
 * paths with "..", ";" or "//" before any filter runs, so the exemptions cannot be dodged with path tricks.
 */
public class OnboardingGateFilter extends OncePerRequestFilter {

    /** A URL (and optionally one HTTP method) that works before onboarding. */
    record Exemption(String method, String pathPattern) {
    }

    static final List<Exemption> EXEMPT = List.of(
            // What the onboarding screen itself needs: read the founder, then submit the profile. Method-specific,
            // so a later PATCH /me (profile edit, OP-024) is NOT available before onboarding.
            new Exemption("GET", "/api/v1/me"),
            new Exemption("POST", "/api/v1/me/onboarding"),
            // The stage and sector dropdowns of the onboarding form. GET only.
            new Exemption("GET", "/api/v1/lookups/**"),
            // A public form (OP-040): a signed-in founder who has not onboarded may still apply to be a mentor.
            new Exemption("POST", "/api/v1/mentors/apply"),
            // Signing up, logging in, refreshing tokens, verification, password reset, the OAuth code exchange.
            new Exemption(null, "/api/v1/auth/**"),
            // Public URLs: a valid token on a health check or the API docs must not break them.
            new Exemption(null, "/actuator/health/**"),
            new Exemption(null, "/swagger-ui.html"),
            new Exemption(null, "/swagger-ui/**"),
            new Exemption(null, "/v3/api-docs/**"));

    private static final AntPathMatcher PATHS = new AntPathMatcher();

    private final JsonSecurityErrorHandler errors;

    public OnboardingGateFilter(JsonSecurityErrorHandler errors) {
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (mustFinishOnboarding(SecurityContextHolder.getContext().getAuthentication()) && !isExempt(request)) {
            errors.write(request, response, HttpStatus.FORBIDDEN, "ONBOARDING_REQUIRED",
                    "Complete your profile (POST /api/v1/me/onboarding) before using the platform");
            return;
        }
        chain.doFilter(request, response);
    }

    /** Only a real founder login can be gated; anonymous callers and anything else pass through. */
    private static boolean mustFinishOnboarding(Authentication authentication) {
        return authentication != null
                && authentication.getPrincipal() instanceof AuthenticatedFounder me
                && me.role() == Role.FOUNDER
                && !me.onboarded();
    }

    static boolean isExempt(HttpServletRequest request) {
        String path = request.getRequestURI();
        return EXEMPT.stream().anyMatch(rule ->
                (rule.method() == null || rule.method().equalsIgnoreCase(request.getMethod()))
                        && PATHS.match(rule.pathPattern(), path));
    }
}
