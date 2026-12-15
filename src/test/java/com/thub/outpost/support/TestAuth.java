package com.thub.outpost.support;

import static com.thub.outpost.support.FounderBuilder.aFounder;

import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.founder.security.TokenService;
import org.springframework.stereotype.Component;

/**
 * Real access tokens for tests, signed by the application's own TokenService, so requests go through the real
 * JwtAuthFilter exactly as in production:
 *
 * <pre>
 * &#64;Autowired TestAuth auth;
 *
 * mockMvc.perform(get("/api/v1/me").header("Authorization", auth.newFounderBearer()))
 * </pre>
 *
 * A Spring bean (component scanning also finds test classes under com.thub.outpost), so integration tests autowire
 * it. Each call saves a new verified founder with a random email; test classes clean the founder table themselves.
 * OP-026 adds the variants (unverified, not onboarded, expired, tampered).
 */
@Component
public class TestAuth {

    private final FounderRepository founders;
    private final TokenService tokens;

    public TestAuth(FounderRepository founders, TokenService tokens) {
        this.founders = founders;
        this.tokens = tokens;
    }

    /** "Bearer ..." header value for a new, verified FOUNDER. */
    public String newFounderBearer() {
        return bearerFor(founders.save(aFounder().verified().build()));
    }

    /** "Bearer ..." header value for a new, verified ADMIN. */
    public String newAdminBearer() {
        return bearerFor(founders.save(aFounder().admin().verified().build()));
    }

    /** "Bearer ..." header value for an already saved founder. */
    public String bearerFor(Founder founder) {
        return bearer(tokens.issueAccessToken(founder.getId(), founder.getRole(), founder.getEmail()));
    }

    /** Value for the Authorization header. */
    public static String bearer(String token) {
        return "Bearer " + token;
    }
}
