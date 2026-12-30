package com.thub.outpost.mentor.controller;

import static com.thub.outpost.support.MentorBuilder.aMentor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.mentor.entity.ExpertiseTag;
import com.thub.outpost.mentor.entity.Mentor;
import com.thub.outpost.mentor.entity.MentorStatus;
import com.thub.outpost.mentor.repository.ExpertiseTagRepository;
import com.thub.outpost.mentor.repository.MentorRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.util.Iterator;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** OP-039: the mentor detail page through the real security chain and a real Postgres. */
class MentorDetailIT extends AbstractIntegrationTest {

    private static final String URL = "/api/v1/mentors/";

    @Autowired
    MockMvc mockMvc;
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
    JdbcTemplate jdbc;

    ExpertiseTag pricing;
    ExpertiseTag fundraising;
    String founder;

    @BeforeEach
    void setUp() {
        cleaner.clean("mentor", "expertise_tag", "founder");
        pricing = tags.save(new ExpertiseTag("Pricing"));
        fundraising = tags.save(new ExpertiseTag("Fundraising"));
        founder = auth.newFounderBearer();
    }

    private ResultActions fetch(Object id) throws Exception {
        return mockMvc.perform(get(URL + id).header(HttpHeaders.AUTHORIZATION, founder));
    }

    private Set<String> keysOf(ResultActions result) throws Exception {
        JsonNode body = json.readTree(result.andReturn().getResponse().getContentAsString());
        Set<String> keys = new TreeSet<>();
        Iterator<String> names = body.fieldNames();
        names.forEachRemaining(keys::add);
        return keys;
    }

    // ---- an approved mentor ----------------------------------------------------------------------

    @Test
    void anApprovedMentor_is200_withEverythingBeforeBooking() throws Exception {
        Mentor mentor = mentors.saveAndFlush(aMentor().named("Asha Rao").withHeadline("CTO at Acme")
                .withPhoto("https://cdn.example/asha.png").withBio("Built three startups")
                .withExperience("15 years in SaaS").withCalcomUrl("https://cal.com/asha")
                .withTags(pricing, fundraising).withLink("LinkedIn", "https://linkedin.example/asha")
                .withLink("Website", "https://asha.example").published().build());

        fetch(mentor.getId()).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.id").value(mentor.getId().toString()))
                .andExpect(jsonPath("$.name").value("Asha Rao"))
                .andExpect(jsonPath("$.headline").value("CTO at Acme"))
                .andExpect(jsonPath("$.photoUrl").value("https://cdn.example/asha.png"))
                .andExpect(jsonPath("$.bio").value("Built three startups"))
                .andExpect(jsonPath("$.experience").value("15 years in SaaS"))
                .andExpect(jsonPath("$.expertise", contains("Fundraising", "Pricing")))
                .andExpect(jsonPath("$.links", hasSize(2)))
                .andExpect(jsonPath("$.links[0].label").value("LinkedIn"))
                .andExpect(jsonPath("$.links[0].url").value("https://linkedin.example/asha"))
                .andExpect(jsonPath("$.links[1].label").value("Website"))
                .andExpect(jsonPath("$.bookingUrl").value("https://cal.com/asha"));
    }

    @Test
    void theBookingUrl_isTheCalcomUrl_andNothingInternalIsShown() throws Exception {
        Mentor mentor = mentors.saveAndFlush(aMentor().published().build());

        ResultActions result = fetch(mentor.getId()).andExpect(status().isOk());

        assertThat(keysOf(result)).containsExactlyInAnyOrder("id", "name", "photoUrl", "headline", "bio", "experience",
                "expertise", "links", "bookingUrl");
    }

    @Test
    void aMentorWithoutTagsOrLinks_hasEmptyLists_notNull() throws Exception {
        Mentor mentor = mentors.saveAndFlush(aMentor().published().build());

        fetch(mentor.getId()).andExpect(status().isOk()).andExpect(jsonPath("$.expertise", hasSize(0)))
                .andExpect(jsonPath("$.links", hasSize(0))).andExpect(jsonPath("$.bio").value((Object) null));
    }

    // ---- everyone else is a 404 ------------------------------------------------------------------

    @Test
    void aPendingMentor_is404_exactlyLikeAnUnknownId() throws Exception {
        Mentor pending = mentors.saveAndFlush(aMentor().named("Secret applicant").withBio("Secret bio").build());

        String body = fetch(pending.getId()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MENTOR_NOT_FOUND")).andReturn().getResponse().getContentAsString();
        fetch(UUID.randomUUID()).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("MENTOR_NOT_FOUND"));
        assertThat(body).doesNotContain("Secret"); // nothing about the applicant leaks into the error
    }

    @Test
    void aRejectedMentor_andAnApprovedButUnpublishedMentor_are404() throws Exception {
        Mentor rejected = mentors.saveAndFlush(aMentor().withStatus(MentorStatus.REJECTED).build());
        Mentor unpublished = mentors.saveAndFlush(aMentor().approved().build());

        fetch(rejected.getId()).andExpect(status().isNotFound());
        fetch(unpublished.getId()).andExpect(status().isNotFound());
    }

    @Test
    void aMentorWhoIsUnpublishedLater_disappears() throws Exception {
        Mentor mentor = mentors.saveAndFlush(aMentor().published().build());
        fetch(mentor.getId()).andExpect(status().isOk());

        jdbc.update("UPDATE mentor SET published = false WHERE id = ?", mentor.getId());

        fetch(mentor.getId()).andExpect(status().isNotFound());
    }

    @Test
    void aMalformedId_is400() throws Exception {
        fetch("not-a-uuid").andExpect(status().isBadRequest());
    }

    // ---- documentation and access ----------------------------------------------------------------

    @Test
    void theEndpoint_isDocumented_andSaysOutpostStoresNoBookings() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/mentors/{id}'].get.tags[0]").value("Mentors"))
                .andExpect(jsonPath("$.paths['/api/v1/mentors/{id}'].get.summary",
                        org.hamcrest.Matchers.containsString("stores no bookings")))
                .andExpect(jsonPath("$.paths['/api/v1/mentors/{id}'].get.responses['404']").exists());
    }

    @Test
    void anonymousIs401_andAnUnonboardedFounderIs403() throws Exception {
        Mentor mentor = mentors.saveAndFlush(aMentor().published().build());

        mockMvc.perform(get(URL + mentor.getId())).andExpect(status().isUnauthorized());
        mockMvc.perform(get(URL + mentor.getId()).header(HttpHeaders.AUTHORIZATION, auth.newNotOnboardedFounderBearer()))
                .andExpect(status().isForbidden());
    }
}
