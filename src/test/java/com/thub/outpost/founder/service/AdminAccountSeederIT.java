package com.thub.outpost.founder.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.Role;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.FounderBuilder;
import com.thub.outpost.support.TestDataCleaner;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

/** OP-027: the admin account created at startup, and signing in with it through the normal login endpoint. */
class AdminAccountSeederIT extends AbstractIntegrationTest {

    private static final String EMAIL = "tHub.Admin@Example.com";
    private static final String PASSWORD = "a-strong-admin-password";

    @Autowired
    MockMvc mockMvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    TestDataCleaner cleaner;
    @Autowired
    FounderRepository founders;
    @Autowired
    FounderAccountService accounts;
    @Autowired
    PasswordEncoder passwordEncoder;

    @BeforeEach
    void clean() {
        cleaner.clean("founder");
    }

    private AdminAccountSeeder seeder(String email, String password) {
        return new AdminAccountSeeder(new AdminProperties(email, password), founders, accounts, passwordEncoder);
    }

    @Test
    void createsAVerifiedAdmin_withAHashedPassword_andNothingElse() {
        seeder(EMAIL, PASSWORD).seed();

        Founder admin = founders.findByEmail("thub.admin@example.com").orElseThrow(); // stored normalised
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(admin.isEmailVerified()).isTrue();
        assertThat(admin.isOnboarded()).isFalse();
        assertThat(admin.getPasswordHash()).isNotEqualTo(PASSWORD).startsWith("$2");
        assertThat(passwordEncoder.matches(PASSWORD, admin.getPasswordHash())).isTrue();
    }

    @Test
    void runningTwice_createsOneAdmin_andKeepsTheFirstPassword() {
        seeder(EMAIL, PASSWORD).seed();
        seeder(EMAIL, "a-different-password-later").seed();

        assertThat(founders.count()).isEqualTo(1);
        Founder admin = founders.findByEmail("thub.admin@example.com").orElseThrow();
        assertThat(passwordEncoder.matches(PASSWORD, admin.getPasswordHash())).isTrue();
    }

    @Test
    void neverPromotesAnExistingFounder() {
        founders.save(FounderBuilder.aFounder().withEmail("thub.admin@example.com").verified().build());

        seeder(EMAIL, PASSWORD).seed();

        assertThat(founders.findByEmail("thub.admin@example.com").orElseThrow().getRole()).isEqualTo(Role.FOUNDER);
    }

    @Test
    void doesNothing_whenNotConfigured() {
        seeder(null, null).seed();
        seeder("", "").seed();
        seeder(EMAIL, " ").seed();

        assertThat(founders.count()).isZero();
    }

    @Test
    void refusesAPasswordSignUpWouldRefuse() {
        assertThatThrownBy(() -> seeder(EMAIL, "short").seed()).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> seeder(EMAIL, "x".repeat(73)).seed()).isInstanceOf(IllegalStateException.class);
        assertThat(founders.count()).isZero();
    }

    @Test
    void theAdminSignsInThroughTheNormalLogin_andReachesAdminEndpoints() throws Exception {
        seeder(EMAIL, PASSWORD).seed();

        String body = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "thub.admin@example.com",
                                "password", PASSWORD))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode tokens = json.readTree(body);
        String access = tokens.get("accessToken").asText();

        mockMvc.perform(get("/api/v1/admin/grants").header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMIN"));
    }
}
