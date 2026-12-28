package com.thub.outpost.founder.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** OP-024: PUT /api/v1/me/password, and unlinking sign-in methods (DELETE /api/v1/me/identities/{provider}). */
class PasswordChangeIT extends AbstractIntegrationTest {

    private static final String OLD = "old password 123";
    private static final String NEW = "brand new password 456";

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

    Founder founder;
    String email;
    String bearer;

    @BeforeEach
    void setUp() {
        cleaner.clean("founder");
        founder = save(FounderBuilder.aFounder().verified().withPasswordHash(encoder.encode(OLD)));
        email = founder.getEmail();
        bearer = auth.bearerFor(founder);
    }

    private Founder save(FounderBuilder builder) {
        return founders.save(builder.onboarded(stages.findByActiveTrueOrderBySortOrderAscNameAsc().get(0),
                sectors.findByActiveTrueOrderBySortOrderAscNameAsc().get(0)).build());
    }

    private ResultActions change(String bearer, String current, String next) throws Exception {
        return mockMvc.perform(put("/api/v1/me/password").header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("currentPassword", current, "newPassword", next))));
    }

    private ResultActions login(String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", password))));
    }

    @Test
    void aWrongCurrentPassword_is400_andNothingChanges() throws Exception {
        change(bearer, "not the password", NEW).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INVALID"))
                .andExpect(jsonPath("$.errors[?(@.field == 'currentPassword')]").isNotEmpty());

        login(OLD).andExpect(status().isOk());
    }

    @Test
    void aNewPassword_works_andTheOldOneStopsWorking() throws Exception {
        change(bearer, OLD, NEW).andExpect(status().isNoContent());

        login(NEW).andExpect(status().isOk());
        login(OLD).andExpect(status().isUnauthorized());
    }

    @Test
    void changingThePassword_revokesEveryRefreshToken() throws Exception {
        JsonNode tokens = json.readTree(login(OLD).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString());
        String refresh = tokens.get("refreshToken").asText();

        change(bearer, OLD, NEW).andExpect(status().isNoContent());

        mockMvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("refreshToken", refresh))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void theNewPasswordMustMeetThePolicy() throws Exception {
        change(bearer, OLD, "short").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'newPassword')]").isNotEmpty());
        change(bearer, OLD, "x".repeat(73)).andExpect(status().isBadRequest());
        change(bearer, "", NEW).andExpect(status().isBadRequest());
        login(OLD).andExpect(status().isOk());
    }

    @Test
    void anAccountWithoutAPassword_gets409_pointingAtForgotPassword() throws Exception {
        Founder googleOnly = save(FounderBuilder.aFounder().verified().withIdentity(IdentityProvider.GOOGLE, "g-1"));

        change(auth.bearerFor(googleOnly), OLD, NEW).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_PASSWORD"));
    }

    @Test
    void anonymous_is401() throws Exception {
        mockMvc.perform(put("/api/v1/me/password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\": \"a\", \"newPassword\": \"b\"}"))
                .andExpect(status().isUnauthorized());
        assertThat(founders.findById(founder.getId()).orElseThrow().hasPassword()).isTrue();
    }
}
