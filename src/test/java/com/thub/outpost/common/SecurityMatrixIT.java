package com.thub.outpost.common;

import static com.thub.outpost.support.ChallengeBuilder.aChallenge;
import static com.thub.outpost.support.GrantBuilder.aGrant;
import static com.thub.outpost.support.MentorBuilder.aMentor;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thub.outpost.challenge.repository.ChallengeRepository;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.grant.repository.GrantRepository;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.mentor.repository.MentorRepository;
import com.thub.outpost.lookup.repository.StageRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.FounderBuilder;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * OP-026: the security matrix. One table row per endpoint, checked as anonymous, as a founder and as a founder who has
 * not onboarded. If someone adds an endpoint and gets its protection wrong, the row for it is where it shows.
 *
 * "Reachable" below means the request got past security and was handled by the controller: the status is then the
 * controller's own (an empty body is a 400, an unknown id is a 404, and so on). That is the point: a 401 or 403 would
 * mean security stopped it first. Admin routes are in AdminRoutesSecurityIT.
 */
class SecurityMatrixIT extends AbstractIntegrationTest {

    @Autowired
    MockMvc mockMvc;
    @Autowired
    TestDataCleaner cleaner;
    @Autowired
    TestAuth auth;
    @Autowired
    FounderRepository founders;
    @Autowired
    GrantRepository grants;
    @Autowired
    ChallengeRepository challenges;
    @Autowired
    MentorRepository mentors;
    @Autowired
    StageRepository stages;
    @Autowired
    SectorRepository sectors;

    String grantId;
    String challengeId;
    String mentorId;
    String founderBearer;
    String notOnboardedBearer;

    @BeforeEach
    void setUp() {
        cleaner.clean("founder", "grant", "corporate_challenge", "mentor", "expertise_tag");
        grantId = grants.save(aGrant().published().build()).getId().toString();
        mentorId = mentors.save(aMentor().published().build()).getId().toString();
        challengeId = challenges.save(aChallenge(sectors.findByActiveTrueOrderBySortOrderAscNameAsc().get(0))
                .published().build()).getId().toString();
        Founder founder = founders.save(FounderBuilder.aFounder().verified().onboarded(
                stages.findByActiveTrueOrderBySortOrderAscNameAsc().get(0),
                sectors.findByActiveTrueOrderBySortOrderAscNameAsc().get(0)).build());
        founderBearer = auth.bearerFor(founder);
        notOnboardedBearer = auth.newNotOnboardedFounderBearer();
    }

    private MockHttpServletRequestBuilder request(String method, String url, String authorization) {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders
                .request(HttpMethod.valueOf(method), url.replace("{grantId}", grantId).replace("{challengeId}", challengeId)
                .replace("{mentorId}", mentorId))
                .contentType(MediaType.APPLICATION_JSON).content("{}");
        return authorization == null ? request : request.header(HttpHeaders.AUTHORIZATION, authorization);
    }

    // ---- public: no token needed -----------------------------------------------------------------

    /** method, url, status when reachable. */
    static Stream<Arguments> publicRoutes() {
        return Stream.of(
                Arguments.of("GET", "/actuator/health", 200),
                Arguments.of("GET", "/v3/api-docs", 200),
                Arguments.of("GET", "/swagger-ui/index.html", 200),
                Arguments.of("GET", "/api/v1/lookups/stages", 200),
                Arguments.of("GET", "/api/v1/lookups/sectors", 200),
                Arguments.of("GET", "/oauth2/authorization/google", 302),
                Arguments.of("POST", "/api/v1/mentors/apply", 400),
                Arguments.of("POST", "/api/v1/auth/signup", 400),
                Arguments.of("POST", "/api/v1/auth/login", 400),
                Arguments.of("POST", "/api/v1/auth/verify", 400),
                Arguments.of("POST", "/api/v1/auth/resend-verification", 400),
                Arguments.of("POST", "/api/v1/auth/refresh", 400),
                Arguments.of("POST", "/api/v1/auth/forgot-password", 400),
                Arguments.of("POST", "/api/v1/auth/reset-password", 400),
                Arguments.of("POST", "/api/v1/auth/oauth/exchange", 400));
    }

    @ParameterizedTest(name = "{0} {1}: anonymous gets {2}")
    @MethodSource("publicRoutes")
    void publicRoutes_areReachableAnonymously(String method, String url, int expected) throws Exception {
        mockMvc.perform(request(method, url, null)).andExpect(status().is(expected));
    }

    @ParameterizedTest(name = "{0} {1}: a founder gets the same {2}")
    @MethodSource("publicRoutes")
    void publicRoutes_behaveTheSameWithAToken(String method, String url, int expected) throws Exception {
        mockMvc.perform(request(method, url, founderBearer)).andExpect(status().is(expected));
    }

    // ---- founder routes: a token is needed -------------------------------------------------------

    /** method, url, status for an onboarded founder. */
    static Stream<Arguments> founderRoutes() {
        return Stream.of(
                Arguments.of("GET", "/api/v1/me", 200),
                Arguments.of("PATCH", "/api/v1/me", 200),
                Arguments.of("GET", "/api/v1/me/identities", 200),
                Arguments.of("DELETE", "/api/v1/me/identities/GOOGLE", 404),
                Arguments.of("PUT", "/api/v1/me/password", 400),
                Arguments.of("POST", "/api/v1/me/onboarding", 400),
                Arguments.of("GET", "/api/v1/grants", 200),
                Arguments.of("GET", "/api/v1/grants/{grantId}", 200),
                Arguments.of("GET", "/api/v1/mentors", 200),
                Arguments.of("GET", "/api/v1/mentors/{mentorId}", 200),
                Arguments.of("GET", "/api/v1/challenges", 200),
                Arguments.of("GET", "/api/v1/challenges/themes", 200),
                Arguments.of("GET", "/api/v1/challenges/{challengeId}", 200),
                Arguments.of("GET", "/api/v1/challenges/{challengeId}/apply", 200),
                Arguments.of("POST", "/api/v1/lookups/stages", 405)); // GET-only public; a write needs a token
    }

    @ParameterizedTest(name = "{0} {1}: anonymous gets 401")
    @MethodSource("founderRoutes")
    void founderRoutes_needAToken(String method, String url, int ignored) throws Exception {
        mockMvc.perform(request(method, url, null)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @ParameterizedTest(name = "{0} {1}: an onboarded founder gets {2}")
    @MethodSource("founderRoutes")
    void founderRoutes_workForAnOnboardedFounder(String method, String url, int expected) throws Exception {
        mockMvc.perform(request(method, url, founderBearer)).andExpect(status().is(expected));
    }

    /** The gate: before onboarding only GET /me and the onboarding POST get through. */
    static Stream<Arguments> routesBlockedBeforeOnboarding() {
        return founderRoutes().filter(args -> {
            String method = (String) args.get()[0];
            String url = (String) args.get()[1];
            return !(method.equals("GET") && url.equals("/api/v1/me"))
                    && !(method.equals("POST") && url.equals("/api/v1/me/onboarding"))
                    && !url.equals("/api/v1/lookups/stages");
        });
    }

    @ParameterizedTest(name = "{0} {1}: a not-onboarded founder gets 403 ONBOARDING_REQUIRED")
    @MethodSource("routesBlockedBeforeOnboarding")
    void founderRoutes_areGatedBeforeOnboarding(String method, String url, int ignored) throws Exception {
        mockMvc.perform(request(method, url, notOnboardedBearer)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ONBOARDING_REQUIRED"));
    }

    @ParameterizedTest(name = "{0} {1}: a not-onboarded founder still gets through")
    @MethodSource("routesOpenBeforeOnboarding")
    void theOnboardingRoutes_workBeforeOnboarding(String method, String url, int expected) throws Exception {
        mockMvc.perform(request(method, url, notOnboardedBearer)).andExpect(status().is(expected));
    }

    static Stream<Arguments> routesOpenBeforeOnboarding() {
        return Stream.of(
                Arguments.of("GET", "/api/v1/me", 200),
                Arguments.of("POST", "/api/v1/me/onboarding", 400));
    }
}
