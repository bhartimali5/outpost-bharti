package com.thub.outpost.founder.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.lookup.repository.StageRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.FounderBuilder;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** OP-024: DELETE /api/v1/me/identities/{provider}. The last way to sign in can never be removed. */
class UnlinkIdentityIT extends AbstractIntegrationTest {

    private static final String PASSWORD = "a long enough password";

    @Autowired
    MockMvc mockMvc;
    @Autowired
    ObjectMapper json;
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
    @Autowired
    PasswordEncoder encoder;
    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        cleaner.clean("founder");
    }

    private Founder save(FounderBuilder builder) {
        return founders.save(builder.verified().onboarded(stages.findByActiveTrueOrderBySortOrderAscNameAsc().get(0),
                sectors.findByActiveTrueOrderBySortOrderAscNameAsc().get(0)).build());
    }

    private ResultActions unlink(Founder founder, String provider) throws Exception {
        return mockMvc.perform(delete("/api/v1/me/identities/" + provider)
                .header(HttpHeaders.AUTHORIZATION, auth.bearerFor(founder)));
    }

    private Founder emailAndGoogle() {
        return save(FounderBuilder.aFounder().withPasswordHash(encoder.encode(PASSWORD))
                .withIdentity(IdentityProvider.EMAIL, "x").withIdentity(IdentityProvider.GOOGLE, "g-1"));
    }

    @Test
    void unlinkingTheOnlyIdentity_is409() throws Exception {
        Founder founder = save(FounderBuilder.aFounder().withIdentity(IdentityProvider.GOOGLE, "g-1"));

        unlink(founder, "GOOGLE").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_SIGN_IN_METHOD"));

        mockMvc.perform(get("/api/v1/me/identities").header(HttpHeaders.AUTHORIZATION, auth.bearerFor(founder)))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void unlinkingGoogle_keepsEmailLogin() throws Exception {
        Founder founder = emailAndGoogle();

        unlink(founder, "GOOGLE").andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/me/identities").header(HttpHeaders.AUTHORIZATION, auth.bearerFor(founder)))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].provider").value("EMAIL"));
        login(founder).andExpect(status().isOk());
    }

    @Test
    void unlinkingEmail_deletesThePassword_soEmailLoginStops() throws Exception {
        Founder founder = emailAndGoogle();

        unlink(founder, "EMAIL").andExpect(status().isNoContent());

        login(founder).andExpect(status().isUnauthorized());
        assertThat(founders.findById(founder.getId()).orElseThrow().hasPassword()).isFalse();
    }

    @Test
    void aProviderThatIsNotLinked_is404() throws Exception {
        Founder founder = emailAndGoogle();

        unlink(founder, "LINKEDIN").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("IDENTITY_NOT_FOUND"));
    }

    @Test
    void anUnknownProviderName_is400() throws Exception {
        unlink(emailAndGoogle(), "FACEBOOK").andExpect(status().isBadRequest());
    }

    @Test
    void anotherFoundersIdentitiesAreNeverTouched() throws Exception {
        Founder me = emailAndGoogle();
        Founder other = save(FounderBuilder.aFounder().withIdentity(IdentityProvider.GOOGLE, "g-2")
                .withIdentity(IdentityProvider.EMAIL, "y").withPasswordHash(encoder.encode(PASSWORD)));

        unlink(me, "GOOGLE").andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM founder_identity WHERE founder_id = ?",
                Integer.class, other.getId())).isEqualTo(2);
    }

    @Test
    void anonymous_is401() throws Exception {
        mockMvc.perform(delete("/api/v1/me/identities/GOOGLE")).andExpect(status().isUnauthorized());
    }

    private ResultActions login(Founder founder) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", founder.getEmail(), "password", PASSWORD))));
    }
}
