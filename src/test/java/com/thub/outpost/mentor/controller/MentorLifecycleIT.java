package com.thub.outpost.mentor.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.mentor.repository.ExpertiseTagRepository;
import com.thub.outpost.mentor.repository.MentorRepository;
import com.thub.outpost.mentor.service.ApplicationRateLimiter;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.AdminMvc;
import com.thub.outpost.support.FakeEmailSender;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

/**
 * OP-042 lifecycle: an applicant submits a form, T-Hub approves, the mentor appears on the founder side, then is
 * soft-deleted. Every step is exercised in one test so the interaction between the parts is visible.
 */
class MentorLifecycleIT extends AbstractIntegrationTest {

    @Autowired
    WebApplicationContext context;
    @Autowired
    ObjectMapper json;
    @Autowired
    TestDataCleaner cleaner;
    @Autowired
    TestAuth auth;
    @Autowired
    MentorRepository mentors;
    @Autowired
    ExpertiseTagRepository tags;
    @Autowired
    FakeEmailSender mail;
    @Autowired
    ApplicationRateLimiter limiter;
    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MockMvc mockMvc;
    MockMvc adminMvc;

    @BeforeEach
    @AfterEach
    void tidy() {
        cleaner.clean("mentor", "expertise_tag", "founder");
        mail.clear();
        limiter.clear();
        adminMvc = AdminMvc.build(context, auth.newAdminBearer());
    }

    private Map<String, Object> applyForm(String email) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", "Asha Rao");
        body.put("email", email);
        body.put("headline", "CTO at Acme");
        body.put("bio", "Built three startups.");
        body.put("expertise", List.of("Fundraising", "Pricing"));
        body.put("calcomUrl", "https://cal.com/asha");
        return body;
    }

    @Test
    void fullLifecycle_applyApproveSoftDelete() throws Exception {
        String founder = auth.newFounderBearer();

        // 1. Apply: 202, mentor is PENDING and invisible to founders
        mockMvc.perform(post("/api/v1/mentors/apply").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(applyForm("asha@example.com"))))
                .andExpect(status().isAccepted());
        String mentorId = jdbc.queryForObject("SELECT id::text FROM mentor", String.class);
        mockMvc.perform(get("/api/v1/mentors").header(HttpHeaders.AUTHORIZATION, founder))
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/api/v1/mentors/" + mentorId).header(HttpHeaders.AUTHORIZATION, founder))
                .andExpect(status().isNotFound());

        // 2. Admin approves: mentor is published, founder sees it
        adminMvc.perform(post("/api/v1/admin/mentors/" + mentorId + "/approve")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED")).andExpect(jsonPath("$.published").value(true));
        assertThat(mail.sentTo("asha@example.com")).hasSize(1);
        assertThat(mail.sentTo("asha@example.com").get(0).subject()).contains("approved");
        mockMvc.perform(get("/api/v1/mentors").header(HttpHeaders.AUTHORIZATION, founder))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Asha Rao"))
                .andExpect(jsonPath("$.content[0].expertise", contains("Fundraising", "Pricing")));
        mockMvc.perform(get("/api/v1/mentors/" + mentorId).header(HttpHeaders.AUTHORIZATION, founder))
                .andExpect(status().isOk()).andExpect(jsonPath("$.bookingUrl").value("https://cal.com/asha"));

        // 3. Admin soft-deletes: mentor disappears from founders, row is kept
        adminMvc.perform(delete("/api/v1/admin/mentors/" + mentorId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(false)).andExpect(jsonPath("$.deletedAt").isNotEmpty());
        mockMvc.perform(get("/api/v1/mentors").header(HttpHeaders.AUTHORIZATION, founder))
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/api/v1/mentors/" + mentorId).header(HttpHeaders.AUTHORIZATION, founder))
                .andExpect(status().isNotFound());
        adminMvc.perform(get("/api/v1/admin/mentors/" + mentorId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedAt").isNotEmpty()); // row still exists
        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor", Integer.class)).isEqualTo(1);
    }

    @Test
    void rejectedApplicant_canApplyAgain_afterDecision() throws Exception {
        mockMvc.perform(post("/api/v1/mentors/apply").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(applyForm("ravi@example.com")))).andExpect(status().isAccepted());
        String mentorId = jdbc.queryForObject("SELECT id::text FROM mentor", String.class);
        adminMvc.perform(post("/api/v1/admin/mentors/" + mentorId + "/reject").contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\": \"Not enough experience yet\"}")).andExpect(status().isOk());
        assertThat(mail.sentTo("ravi@example.com")).hasSize(1);
        assertThat(mail.sentTo("ravi@example.com").get(0).body()).contains("Not enough experience yet");

        // After rejection the same email can apply again
        mockMvc.perform(post("/api/v1/mentors/apply").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(applyForm("RAVI@Example.com")))).andExpect(status().isAccepted());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor_application", Integer.class)).isEqualTo(2);
    }
}
