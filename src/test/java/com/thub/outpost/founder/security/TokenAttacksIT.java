package com.thub.outpost.founder.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.lookup.repository.StageRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.FounderBuilder;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * OP-026: what the security chain does with bad tokens. Every bad token must end the same way on a protected
 * endpoint (401 UNAUTHENTICATED, same body), and must never break a public endpoint.
 */
class TokenAttacksIT extends AbstractIntegrationTest {

    @Autowired
    MockMvc mockMvc;
    @Autowired
    TestDataCleaner cleaner;
    @Autowired
    TestAuth auth;
    @Autowired
    FounderRepository founders;
    @Autowired
    StageRepository stages;
    @Autowired
    SectorRepository sectors;

    Founder founder;

    @BeforeEach
    void setUp() {
        cleaner.clean("founder");
        founder = founders.save(FounderBuilder.aFounder().verified().onboarded(
                stages.findByActiveTrueOrderBySortOrderAscNameAsc().get(0),
                sectors.findByActiveTrueOrderBySortOrderAscNameAsc().get(0)).build());
    }

    private ResultActions me(String authorization) throws Exception {
        return mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, authorization));
    }

    private void assertRejected(String authorization) throws Exception {
        me(authorization).andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void aGoodToken_works_soTheRejectionsBelowAreReal() throws Exception {
        me(auth.bearerFor(founder)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(founder.getId().toString()));
    }

    @Test
    void anExpiredToken_is401() throws Exception {
        assertRejected(auth.expiredBearerFor(founder));
    }

    @Test
    void aTamperedSignature_is401() throws Exception {
        assertRejected(auth.tamperedBearerFor(founder));
    }

    @Test
    void aTokenSignedForAFounderWhoDoesNotExist_is401() throws Exception {
        assertRejected(auth.bearerForUnknownFounder());
    }

    @Test
    void aTokenForADeletedFounder_is401() throws Exception {
        String bearer = auth.bearerFor(founder);
        cleaner.clean("founder");

        assertRejected(bearer);
    }

    @Test
    void anUnsignedToken_claimingAdmin_is401() throws Exception {
        assertRejected(auth.unsignedAdminBearerFor(founder));
    }

    @Test
    void garbageAndWrongSchemes_are401() throws Exception {
        assertRejected("Bearer not-a-jwt");
        assertRejected("Bearer ");
        assertRejected("Bearer a.b.c");
        assertRejected("Basic " + auth.bearerFor(founder).substring("Bearer ".length()));
        assertRejected(auth.bearerFor(founder).substring("Bearer ".length())); // the token without the scheme
    }

    @Test
    void theRoleInTheToken_isNotTrusted_theDatabaseRowDecides() throws Exception {
        me(auth.bearerClaimingAdminFor(founder)).andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("FOUNDER"));
    }

    @Test
    void aBadToken_doesNotBreakPublicEndpoints() throws Exception {
        String bad = auth.expiredBearerFor(founder);

        mockMvc.perform(get("/api/v1/lookups/stages").header(HttpHeaders.AUTHORIZATION, bad)).andExpect(status().isOk());
        mockMvc.perform(get("/actuator/health").header(HttpHeaders.AUTHORIZATION, bad)).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/auth/login").header(HttpHeaders.AUTHORIZATION, bad)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\": \"a@b.co\", \"password\": \"x\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void anUnverifiedFoundersToken_isAccepted_becauseVerificationIsCheckedAtLogin_notOnEveryRequest() throws Exception {
        // The API never issues this token (login answers 403 EMAIL_NOT_VERIFIED). This documents the current rule:
        // verification is enforced when tokens are issued, not re-checked per request.
        me(auth.newUnverifiedFounderBearer()).andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(false));
    }
}
