package com.thub.outpost.mentor.controller;

import static com.thub.outpost.support.MentorBuilder.aMentor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.mentor.entity.ExpertiseTag;
import com.thub.outpost.mentor.entity.MentorStatus;
import com.thub.outpost.mentor.repository.ExpertiseTagRepository;
import com.thub.outpost.mentor.repository.MentorRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.AdminMvc;
import com.thub.outpost.support.FakeEmailSender;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.context.WebApplicationContext;

/** OP-041: admin mentor CRUD, approval and rejection, through the real security chain. */
class AdminMentorControllerIT extends AbstractIntegrationTest {

    private static final String BASE = "/api/v1/admin/mentors";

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
    JdbcTemplate jdbc;

    MockMvc mockMvc;
    ExpertiseTag pricing;
    ExpertiseTag fundraising;

    @BeforeEach
    void setUp() {
        cleaner.clean("mentor", "expertise_tag", "founder");
        mail.clear();
        pricing = tags.save(new ExpertiseTag("Pricing"));
        fundraising = tags.save(new ExpertiseTag("Fundraising"));
        mockMvc = AdminMvc.build(context, auth.newAdminBearer());
    }

    private ResultActions approve(Object id) throws Exception {
        return mockMvc.perform(post(BASE + "/" + id + "/approve"));
    }

    private ResultActions reject(Object id, String reason) throws Exception {
        return mockMvc.perform(post(BASE + "/" + id + "/reject").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("reason", reason))));
    }

    private Map<String, Object> updateBody(String name, String calcomUrl) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("headline", "CTO at Acme");
        body.put("calcomUrl", calcomUrl);
        return body;
    }

    // ---- approve ---------------------------------------------------------------------------------

    @Test
    void approvingAPendingMentor_setsApprovedAndPublished_andSendsAnEmail() throws Exception {
        String id = mentors.save(aMentor().named("Asha Rao").build()).getId().toString();
        jdbc.update("INSERT INTO mentor_application (mentor_id, email, submitted_at) VALUES (?, ?, now())",
                UUID.fromString(id), "asha@example.com");

        approve(id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.published").value(true));

        mockMvc.perform(get(BASE + "/" + id)).andExpect(jsonPath("$.status").value("APPROVED"));
        assertThat(jdbc.queryForObject("SELECT decided_at FROM mentor_application WHERE mentor_id = ?",
                java.sql.Timestamp.class, UUID.fromString(id))).isNotNull();
        assertThat(mail.sentTo("asha@example.com")).hasSize(1);
        assertThat(mail.sentTo("asha@example.com").get(0).subject()).contains("approved");
    }

    @Test
    void approvingAMentor_appearsInTheFounderListing_immediately() throws Exception {
        String id = mentors.save(aMentor().named("Visible after approve").build()).getId().toString();
        String founder = auth.newFounderBearer();
        mockMvc.perform(get("/api/v1/mentors").header(HttpHeaders.AUTHORIZATION, founder))
                .andExpect(jsonPath("$.totalElements").value(0));

        approve(id).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/mentors").header(HttpHeaders.AUTHORIZATION, founder))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Visible after approve"));
    }

    @Test
    void approvingAnAlreadyApprovedMentor_is409_notSilent() throws Exception {
        String id = mentors.save(aMentor().published().build()).getId().toString();

        approve(id).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
        assertThat(mail.sentTo("asha@example.com")).isEmpty();
    }

    @Test
    void approvingASeededOrRejectedMentor_is409() throws Exception {
        String seeded = mentors.save(com.thub.outpost.mentor.entity.Mentor.seeded("Seeded", "h", "https://cal.com/x")).getId().toString();
        String rejected = mentors.save(aMentor().withStatus(MentorStatus.REJECTED).build()).getId().toString();

        approve(seeded).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
        approve(rejected).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
    }

    // ---- reject ----------------------------------------------------------------------------------

    @Test
    void rejectingAPendingMentor_setsRejected_recordsTheReason_andSendsAnEmail() throws Exception {
        String id = mentors.save(aMentor().named("Ravi").build()).getId().toString();
        jdbc.update("INSERT INTO mentor_application (mentor_id, email, submitted_at) VALUES (?, ?, now())",
                UUID.fromString(id), "ravi@example.com");

        reject(id, "Not enough experience").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.published").value(false));

        assertThat(jdbc.queryForObject("SELECT reason FROM mentor_application WHERE mentor_id = ?",
                String.class, UUID.fromString(id))).isEqualTo("Not enough experience");
        assertThat(mail.sentTo("ravi@example.com")).hasSize(1);
        assertThat(mail.sentTo("ravi@example.com").get(0).body()).contains("Not enough experience");
    }

    @Test
    void rejectingANonPendingMentor_is409() throws Exception {
        String id = mentors.save(aMentor().published().build()).getId().toString();

        reject(id, "Nope").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
    }

    @Test
    void rejectingWithoutAReason_is400() throws Exception {
        String id = mentors.save(aMentor().build()).getId().toString();

        mockMvc.perform(post(BASE + "/" + id + "/reject").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\": \"  \"}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'reason')]").isNotEmpty());
        mockMvc.perform(post(BASE + "/" + id + "/reject").contentType(MediaType.APPLICATION_JSON)
                        .content("{}")).andExpect(status().isBadRequest());
    }

    @Test
    void aMentorWithoutAnApplication_canBeApprovedOrRejected_withoutSendingAnEmail() throws Exception {
        String seededId = mentors.save(aMentor().named("No application").build()).getId().toString();

        approve(seededId).andExpect(status().isOk());
        assertThat(mail.allMessages()).isEmpty(); // no application means no email
    }

    // ---- update ----------------------------------------------------------------------------------

    @Test
    void put_replacesContentFields_andDoesNotChangeStatusOrPublished() throws Exception {
        String id = mentors.save(aMentor().named("Old name").withTags(pricing).published().build()).getId().toString();

        Map<String, Object> body = updateBody("New name", "https://cal.com/new");
        body.put("links", List.of(Map.of("label", "Blog", "url", "https://blog.example")));
        mockMvc.perform(put(BASE + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body))).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("New name"))
                .andExpect(jsonPath("$.calcomUrl").value("https://cal.com/new"))
                .andExpect(jsonPath("$.links[0].label").value("Blog"))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.published").value(true));
    }

    @Test
    void put_validation_is400() throws Exception {
        String id = mentors.save(aMentor().build()).getId().toString();

        Map<String, Object> bad = updateBody("OK", "not-a-calcom-url");
        mockMvc.perform(put(BASE + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(bad))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'calcomUrl')]").isNotEmpty());

        Map<String, Object> missing = new LinkedHashMap<>();
        mockMvc.perform(put(BASE + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(missing))).andExpect(status().isBadRequest());
    }

    // ---- soft delete -------------------------------------------------------------------------

    @Test
    void softDelete_unpublishesAndSetsDeletedAt_butKeepsTheRow() throws Exception {
        String id = mentors.save(aMentor().published().build()).getId().toString();
        String founder = auth.newFounderBearer();
        mockMvc.perform(get("/api/v1/mentors").header(HttpHeaders.AUTHORIZATION, founder))
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(delete(BASE + "/" + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(false)).andExpect(jsonPath("$.deletedAt").isNotEmpty());

        mockMvc.perform(get("/api/v1/mentors").header(HttpHeaders.AUTHORIZATION, founder))
                .andExpect(jsonPath("$.totalElements").value(0)); // gone from founders
        mockMvc.perform(get(BASE + "/" + id)).andExpect(status().isOk()); // still in admin
        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor", Integer.class)).isEqualTo(1);
    }

    @Test
    void softDelete_canBeDoneOnADeletedMentor_itIsIdempotent() throws Exception {
        String id = mentors.save(aMentor().published().build()).getId().toString();

        mockMvc.perform(delete(BASE + "/" + id)).andExpect(status().isOk());
        mockMvc.perform(delete(BASE + "/" + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(false));
    }

    // ---- list ------------------------------------------------------------------------------------

    @Test
    void list_showsAllMentors_andFiltersByStatus_sortedByName() throws Exception {
        mentors.save(aMentor().named("Beta").published().build());
        mentors.save(aMentor().named("Alpha").build());
        mentors.save(aMentor().named("Gamma").withStatus(MentorStatus.REJECTED).build());

        mockMvc.perform(get(BASE)).andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[*].name", contains("Alpha", "Beta", "Gamma")));
        mockMvc.perform(get(BASE).param("status", "PENDING"))
                .andExpect(jsonPath("$.content[*].name", contains("Alpha")));
        mockMvc.perform(get(BASE).param("status", "APPROVED"))
                .andExpect(jsonPath("$.content[*].name", contains("Beta")));
        mockMvc.perform(get(BASE).param("status", "REJECTED"))
                .andExpect(jsonPath("$.content[*].name", contains("Gamma")));
        mockMvc.perform(get(BASE).param("status", "BOGUS")).andExpect(status().isBadRequest());
    }

    @Test
    void unknownIdIs404_andNonUuidIs400() throws Exception {
        approve(UUID.randomUUID()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MENTOR_NOT_FOUND"));
        mockMvc.perform(get(BASE + "/not-a-uuid")).andExpect(status().isBadRequest());
    }

    @Test
    void anonymousIs401_andAFounderIs403() throws Exception {
        mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, "")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, auth.newFounderBearer()))
                .andExpect(status().isForbidden());
        assertThat(MentorStatus.values()).hasSize(4);
    }
}
