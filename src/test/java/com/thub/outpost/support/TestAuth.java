package com.thub.outpost.support;

import static com.thub.outpost.support.FounderBuilder.aFounder;

import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.founder.entity.Role;
import com.thub.outpost.founder.security.JwtProperties;
import com.thub.outpost.founder.security.TokenService;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.lookup.repository.StageRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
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
 *
 * The default founder is fully ONBOARDED, because almost every test wants to reach the real endpoints, and a
 * founder who has not onboarded is blocked from them (OP-023). Use {@link #newNotOnboardedFounderBearer()} for tests
 * about that gate. OP-026 added the other variants: unverified, expired, tampered, unsigned and unknown founder.
 */
@Component
public class TestAuth {

    private final FounderRepository founders;
    private final TokenService tokens;
    private final StageRepository stages;
    private final SectorRepository sectors;
    private final JwtProperties jwtProperties;

    public TestAuth(FounderRepository founders, TokenService tokens, StageRepository stages, SectorRepository sectors,
            JwtProperties jwtProperties) {
        this.founders = founders;
        this.tokens = tokens;
        this.stages = stages;
        this.sectors = sectors;
        this.jwtProperties = jwtProperties;
    }

    /** "Bearer ..." header value for a new, verified, onboarded FOUNDER. */
    public String newFounderBearer() {
        return bearerFor(founders.save(
                aFounder().verified().onboarded(stages.findAll().get(0), sectors.findAll().get(0)).build()));
    }

    /** "Bearer ..." header value for a new, verified FOUNDER who has NOT completed onboarding. */
    public String newNotOnboardedFounderBearer() {
        return bearerFor(founders.save(aFounder().verified().build()));
    }

    /** "Bearer ..." header value for a new, verified ADMIN (an admin is never blocked by the onboarding gate). */
    public String newAdminBearer() {
        return bearerFor(founders.save(aFounder().admin().verified().build()));
    }

    /**
     * "Bearer ..." header value for a founder whose email is NOT verified. The API never issues such a token (login
     * refuses unverified founders), so this exists only to test what the server does if one ever appears.
     */
    public String newUnverifiedFounderBearer() {
        return bearerFor(founders.save(aFounder().build()));
    }

    /** A genuine, correctly signed token for a saved founder, that expired two hours ago. */
    public String expiredBearerFor(Founder founder) {
        Clock twoHoursAgo = Clock.offset(Clock.systemUTC(), Duration.ofHours(-2));
        return bearer(new TokenService(jwtProperties, twoHoursAgo)
                .issueAccessToken(founder.getId(), founder.getRole(), founder.getEmail()));
    }

    /** The same token with one character of the signature changed. */
    public String tamperedBearerFor(Founder founder) {
        String token = tokens.issueAccessToken(founder.getId(), founder.getRole(), founder.getEmail());
        int signatureStart = token.lastIndexOf('.') + 1;
        char first = token.charAt(signatureStart);
        char changed = first == 'A' ? 'B' : 'A';
        return bearer(token.substring(0, signatureStart) + changed + token.substring(signatureStart + 1));
    }

    /** A token claiming role ADMIN for this founder, with the signature removed ("alg": "none"). */
    public String unsignedAdminBearerFor(Founder founder) {
        Base64.Encoder base64 = Base64.getUrlEncoder().withoutPadding();
        String header = base64.encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = base64.encodeToString(("{\"iss\":\"outpost\",\"sub\":\"" + founder.getId()
                + "\",\"role\":\"ADMIN\",\"exp\":" + (System.currentTimeMillis() / 1000 + 3600) + "}")
                .getBytes(StandardCharsets.UTF_8));
        return bearer(header + "." + payload + ".");
    }

    /** A genuine, correctly signed token whose founder id exists in no row (for example a deleted account). */
    public String bearerForUnknownFounder() {
        return bearer(tokens.issueAccessToken(UUID.randomUUID(), Role.FOUNDER, "ghost@example.com"));
    }

    /** A genuine token that CLAIMS role ADMIN for a founder whose row says FOUNDER. */
    public String bearerClaimingAdminFor(Founder founder) {
        return bearer(tokens.issueAccessToken(founder.getId(), Role.ADMIN, founder.getEmail()));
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
