package com.thub.outpost.challenge.controller;

import static com.thub.outpost.support.ChallengeBuilder.aChallenge;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.challenge.entity.Challenge;
import com.thub.outpost.challenge.repository.ChallengeRepository;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.time.LocalDate;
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

/** OP-033: the challenge detail page and the apply link, through the real security chain and a real Postgres. */
class ChallengeDetailIT extends AbstractIntegrationTest {

    private static final String URL = "/api/v1/challenges/";

    @Autowired
    MockMvc mockMvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    TestDataCleaner cleaner;
    @Autowired
    TestAuth auth;
    @Autowired
    ChallengeRepository challenges;
    @Autowired
    SectorRepository sectors;
    @Autowired
    JdbcTemplate jdbc;

    Sector sector;
    String founder;

    @BeforeEach
    void setUp() {
        cleaner.clean("corporate_challenge", "founder");
        sector = sectors.findByActiveTrueOrderBySortOrderAscNameAsc().get(0);
        founder = auth.newFounderBearer();
    }

    private ResultActions fetch(String path) throws Exception {
        return mockMvc.perform(get(URL + path).header(HttpHeaders.AUTHORIZATION, founder));
    }

    private Challenge save(Challenge challenge) {
        return challenges.saveAndFlush(challenge);
    }

    private Set<String> keysOf(ResultActions result) throws Exception {
        JsonNode body = json.readTree(result.andReturn().getResponse().getContentAsString());
        Set<String> keys = new TreeSet<>();
        Iterator<String> names = body.fieldNames();
        names.forEachRemaining(keys::add);
        return keys;
    }

    // ---- the two shapes --------------------------------------------------------------------------

    @Test
    void withoutDetail_itIsTheCardFieldsPlusTheApplyLink_andA200NotA404() throws Exception {
        Challenge c = save(aChallenge(sector).byCorporate("Tata Steel").titled("Cut waste").onTheme("Sustainability")
                .withDeadline(LocalDate.of(2027, 6, 30)).withApplyUrl("https://tata.example/apply")
                .withLogoUrl("https://tata.example/logo.png").published().build());

        ResultActions result = fetch(c.getId().toString()).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.id").value(c.getId().toString()))
                .andExpect(jsonPath("$.corporateName").value("Tata Steel"))
                .andExpect(jsonPath("$.logoUrl").value("https://tata.example/logo.png"))
                .andExpect(jsonPath("$.title").value("Cut waste"))
                .andExpect(jsonPath("$.sector.id").value(sector.getId().toString()))
                .andExpect(jsonPath("$.theme").value("Sustainability"))
                .andExpect(jsonPath("$.deadline").value("2027-06-30"))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.hasDetail").value(false))
                .andExpect(jsonPath("$.applyUrl").value("https://tata.example/apply"));

        assertThat(keysOf(result)).containsExactlyInAnyOrder("id", "corporateName", "logoUrl", "title", "sector",
                "theme", "deadline", "status", "hasDetail", "applyUrl");
    }

    @Test
    void withDetail_itAlsoHasTheWholeDetailSection() throws Exception {
        Challenge c = save(aChallenge(sector).withDetail("Spoilage in the cold chain is 20%").published().build());

        ResultActions result = fetch(c.getId().toString()).andExpect(status().isOk())
                .andExpect(jsonPath("$.hasDetail").value(true))
                .andExpect(jsonPath("$.problemStatement").value("Spoilage in the cold chain is 20%"))
                .andExpect(jsonPath("$.lookingFor").value("A working prototype"))
                .andExpect(jsonPath("$.eligibility").value("Registered startups"))
                .andExpect(jsonPath("$.timeline").value("12 weeks"))
                .andExpect(jsonPath("$.offerType").value("PILOT"))
                .andExpect(jsonPath("$.deadline").isNotEmpty())
                .andExpect(jsonPath("$.applyUrl").isNotEmpty());

        assertThat(keysOf(result)).contains("problemStatement", "lookingFor", "eligibility", "timeline", "offerType");
    }

    @Test
    void extraDetailFieldsWithoutAProblemStatement_areNotShown() throws Exception {
        Challenge c = aChallenge(sector).published().build();
        c.setEligibility("Only if there is a detail section");
        c.setTimeline("Never shown");
        c.setOfferType(com.thub.outpost.challenge.entity.OfferType.POC);
        save(c);

        ResultActions result = fetch(c.getId().toString()).andExpect(status().isOk())
                .andExpect(jsonPath("$.hasDetail").value(false));

        assertThat(keysOf(result)).doesNotContain("eligibility", "timeline", "offerType", "problemStatement");
    }

    @Test
    void aDetailFieldTheCorporateLeftEmpty_isAbsent_notNull() throws Exception {
        Challenge c = aChallenge(sector).withDetail("A problem").published().build();
        c.setTimeline(null);
        c.setOfferType(null);
        save(c);

        ResultActions result = fetch(c.getId().toString()).andExpect(status().isOk())
                .andExpect(jsonPath("$.problemStatement").value("A problem"));

        assertThat(keysOf(result)).doesNotContain("timeline", "offerType");
    }

    @Test
    void neverShowsAdminOnlyFields() throws Exception {
        Challenge c = save(aChallenge(sector).withDetail("A problem").published().build());

        ResultActions result = fetch(c.getId().toString()).andExpect(status().isOk());

        assertThat(keysOf(result)).doesNotContain("published", "createdAt", "updatedAt");
    }

    // ---- closed ----------------------------------------------------------------------------------

    @Test
    void aClosedChallenge_isStillViewable_withItsApplyLinkAndStatusClosed() throws Exception {
        Challenge c = save(aChallenge(sector).withDetail("A problem").published().closed().build());

        fetch(c.getId().toString()).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.applyUrl").value("https://corporate.example/apply"))
                .andExpect(jsonPath("$.problemStatement").value("A problem"));
        fetch(c.getId() + "/apply").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.applyUrl").value("https://corporate.example/apply"));
    }

    // ---- apply -----------------------------------------------------------------------------------

    @Test
    void apply_returnsTheLinkAsJson_notARedirect_andRecordsNothing() throws Exception {
        Challenge c = save(aChallenge(sector).withApplyUrl("https://tata.example/apply?ref=outpost").published().build());
        Object updatedBefore = jdbc.queryForObject("SELECT updated_at FROM corporate_challenge WHERE id = ?",
                java.sql.Timestamp.class, c.getId());
        long rowsBefore = challenges.count();

        fetch(c.getId() + "/apply").andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.applyUrl").value("https://tata.example/apply?ref=outpost"))
                .andExpect(jsonPath("$.status").value("OPEN"));
        fetch(c.getId() + "/apply").andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT updated_at FROM corporate_challenge WHERE id = ?",
                java.sql.Timestamp.class, c.getId())).isEqualTo(updatedBefore); // not even a touch
        assertThat(challenges.count()).isEqualTo(rowsBefore);
    }

    // ---- not found -------------------------------------------------------------------------------

    @Test
    void aDraft_isA404_exactlyLikeAnUnknownId_onBothEndpoints() throws Exception {
        Challenge draft = save(aChallenge(sector).titled("Secret draft").withDetail("Secret").build());

        String draftBody = fetch(draft.getId().toString()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CHALLENGE_NOT_FOUND")).andReturn().getResponse().getContentAsString();
        fetch(draft.getId() + "/apply").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CHALLENGE_NOT_FOUND"));

        UUID unknown = UUID.randomUUID();
        fetch(unknown.toString()).andExpect(status().isNotFound());
        fetch(unknown + "/apply").andExpect(status().isNotFound());
        assertThat(draftBody).doesNotContain("Secret"); // nothing about the draft leaks into the error
    }

    @Test
    void aMalformedId_is400() throws Exception {
        fetch("not-a-uuid").andExpect(status().isBadRequest());
        fetch("not-a-uuid/apply").andExpect(status().isBadRequest());
    }

    @Test
    void anUnpublishedChallenge_disappearsFromTheDetail() throws Exception {
        Challenge c = save(aChallenge(sector).published().build());
        fetch(c.getId().toString()).andExpect(status().isOk());

        jdbc.update("UPDATE corporate_challenge SET published = false WHERE id = ?", c.getId());

        fetch(c.getId().toString()).andExpect(status().isNotFound());
    }

    @Test
    void themesIsNotMistakenForAnId() throws Exception {
        fetch("themes").andExpect(status().isOk());
    }

    // ---- who may call it -------------------------------------------------------------------------

    @Test
    void anonymousIs401_andAnUnonboardedFounderIs403() throws Exception {
        Challenge c = save(aChallenge(sector).published().build());

        mockMvc.perform(get(URL + c.getId())).andExpect(status().isUnauthorized());
        mockMvc.perform(get(URL + c.getId() + "/apply")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(URL + c.getId()).header(HttpHeaders.AUTHORIZATION, auth.newNotOnboardedFounderBearer()))
                .andExpect(status().isForbidden());
    }
}
