package com.thub.outpost.challenge.controller;

import static com.thub.outpost.support.ChallengeBuilder.aChallenge;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.challenge.entity.Challenge;
import com.thub.outpost.challenge.repository.ChallengeRepository;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** OP-032: the founder challenge listing through the real security chain and a real Postgres. */
class ChallengeListingIT extends AbstractIntegrationTest {

    private static final String URL = "/api/v1/challenges";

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

    Sector agri;
    Sector fin;
    String founder;

    @BeforeEach
    void setUp() {
        cleaner.clean("corporate_challenge", "founder");
        List<Sector> active = sectors.findByActiveTrueOrderBySortOrderAscNameAsc();
        agri = active.get(0);
        fin = active.get(1);
        founder = auth.newFounderBearer();
    }

    private ResultActions list(String... params) throws Exception {
        MockHttpServletRequestBuilder request = get(URL).header(HttpHeaders.AUTHORIZATION, founder);
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return mockMvc.perform(request);
    }

    private Challenge save(Challenge challenge) {
        return challenges.saveAndFlush(challenge);
    }

    /** Sets created_at directly, so the "newest" order does not depend on how fast the test runs. */
    private void createdAt(Challenge challenge, String isoUtc) {
        jdbc.update("UPDATE corporate_challenge SET created_at = ? WHERE id = ?",
                OffsetDateTime.parse(isoUtc).withOffsetSameInstant(ZoneOffset.UTC), challenge.getId());
    }

    // ---- what is listed --------------------------------------------------------------------------

    @Test
    void onlyPublishedChallenges_areListed_openAndClosed_withTheirStatus() throws Exception {
        save(aChallenge(agri).titled("Draft").build());
        save(aChallenge(agri).titled("Open").published().build());
        save(aChallenge(agri).titled("Closed").published().closed().build());

        list().andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].title", containsInAnyOrder("Open", "Closed")))
                .andExpect(jsonPath("$.content[?(@.title == 'Closed')].status").value(contains("CLOSED")))
                .andExpect(jsonPath("$.content[?(@.title == 'Open')].status").value(contains("OPEN")));
    }

    @Test
    void aCard_hasExactlyTheCardFields() throws Exception {
        save(aChallenge(agri).byCorporate("Tata Steel").titled("Cut waste").onTheme("Sustainability")
                .withDeadline(LocalDate.of(2027, 6, 30)).withLogoUrl("https://tata.example/logo.png")
                .withDetail("A problem").published().build());

        list().andExpect(jsonPath("$.content[0].id").isNotEmpty())
                .andExpect(jsonPath("$.content[0].corporateName").value("Tata Steel"))
                .andExpect(jsonPath("$.content[0].logoUrl").value("https://tata.example/logo.png"))
                .andExpect(jsonPath("$.content[0].title").value("Cut waste"))
                .andExpect(jsonPath("$.content[0].sector.id").value(agri.getId().toString()))
                .andExpect(jsonPath("$.content[0].sector.name").value(agri.getName()))
                .andExpect(jsonPath("$.content[0].theme").value("Sustainability"))
                .andExpect(jsonPath("$.content[0].deadline").value("2027-06-30"))
                .andExpect(jsonPath("$.content[0].status").value("OPEN"))
                .andExpect(jsonPath("$.content[0].hasDetail").value(true))
                // nothing internal or heavy on a card
                .andExpect(jsonPath("$.content[0].published").doesNotExist())
                .andExpect(jsonPath("$.content[0].applyUrl").doesNotExist())
                .andExpect(jsonPath("$.content[0].problemStatement").doesNotExist())
                .andExpect(jsonPath("$.content[0].createdAt").doesNotExist());
    }

    @Test
    void nothingMatching_is200WithAnEmptyPage_neverA404() throws Exception {
        list().andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0)).andExpect(jsonPath("$.totalPages").value(0));
        save(aChallenge(agri).published().build());
        list("theme", "Nothing like this").andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(0)));
    }

    // ---- filters ---------------------------------------------------------------------------------

    @Test
    void sectorId_filtersBySector() throws Exception {
        save(aChallenge(agri).titled("Agri").published().build());
        save(aChallenge(fin).titled("Fin").published().build());

        list("sectorId", fin.getId().toString()).andExpect(jsonPath("$.content[*].title", contains("Fin")));
    }

    @Test
    void theme_isAnExactMatch() throws Exception {
        save(aChallenge(agri).titled("Green").onTheme("Sustainability").published().build());
        save(aChallenge(agri).titled("Pay").onTheme("Payments").published().build());

        list("theme", "Sustainability").andExpect(jsonPath("$.content[*].title", contains("Green")));
        list("theme", "sustainability").andExpect(jsonPath("$.content", hasSize(0))); // not a partial/any-case match
        list("theme", "Sustain").andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    void corporate_isAnExactMatchOnTheName() throws Exception {
        save(aChallenge(agri).titled("A").byCorporate("Tata Steel").published().build());
        save(aChallenge(agri).titled("B").byCorporate("Infosys").published().build());

        list("corporate", "Tata Steel").andExpect(jsonPath("$.content[*].title", contains("A")));
        list("corporate", "Tata").andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    void status_filtersOpenOrClosed() throws Exception {
        save(aChallenge(agri).titled("Open").published().build());
        save(aChallenge(agri).titled("Closed").published().closed().build());

        list("status", "OPEN").andExpect(jsonPath("$.content[*].title", contains("Open")));
        list("status", "CLOSED").andExpect(jsonPath("$.content[*].title", contains("Closed")));
    }

    @Test
    void filters_combineWithAnd() throws Exception {
        save(aChallenge(agri).titled("Match").byCorporate("Tata").onTheme("Green").published().build());
        save(aChallenge(agri).titled("Other sector").byCorporate("Tata").onTheme("Green").published().build());
        save(aChallenge(fin).titled("Wrong corporate").byCorporate("Infosys").onTheme("Green").published().build());
        save(aChallenge(fin).titled("Match too").byCorporate("Tata").onTheme("Green").published().closed().build());

        list("sectorId", fin.getId().toString(), "corporate", "Tata", "theme", "Green", "status", "CLOSED")
                .andExpect(jsonPath("$.content[*].title", contains("Match too")));
    }

    // ---- keyword ---------------------------------------------------------------------------------

    @Test
    void q_matchesTheTitle_andTheProblemStatement_ignoringCase() throws Exception {
        save(aChallenge(agri).titled("Reduce COLD chain losses").published().build());
        save(aChallenge(agri).titled("Something else").withDetail("Spoilage in the cold storage is high")
                .published().build());
        save(aChallenge(agri).titled("Unrelated").withDetail("Payments").published().build());

        list("q", "cold").andExpect(jsonPath("$.content[*].title",
                containsInAnyOrder("Reduce COLD chain losses", "Something else")));
        list("q", "SPOILAGE").andExpect(jsonPath("$.content[*].title", contains("Something else")));
        list("q", "  cold  ").andExpect(jsonPath("$.totalElements").value(2)); // trimmed
        list("q", "   ").andExpect(jsonPath("$.totalElements").value(3)); // blank = no search
    }

    @Test
    void q_doesNotSearchTheOtherDetailFields_andTreatsPercentAndUnderscoreAsLiterals() throws Exception {
        Challenge hidden = aChallenge(agri).titled("Plain").withDetail("Plain statement").published().build();
        hidden.setLookingFor("zebra crossing sensors");
        save(hidden);
        save(aChallenge(agri).titled("Save 100% of energy").published().build());
        save(aChallenge(agri).titled("Save 100 percent").published().build());
        save(aChallenge(agri).titled("snake_case title").published().build());
        save(aChallenge(agri).titled("snakeXcase title").published().build());

        list("q", "zebra").andExpect(jsonPath("$.content", hasSize(0)));
        list("q", "100%").andExpect(jsonPath("$.content[*].title", contains("Save 100% of energy")));
        list("q", "snake_case").andExpect(jsonPath("$.content[*].title", contains("snake_case title")));
    }

    // ---- sorting and paging ----------------------------------------------------------------------

    @Test
    void sort_newest_isTheDefault_andDeadlineIsSoonestFirst() throws Exception {
        Challenge old = save(aChallenge(agri).titled("Old").withDeadline(LocalDate.of(2099, 1, 1)).published().build());
        Challenge mid = save(aChallenge(agri).titled("Mid").withDeadline(LocalDate.of(2098, 1, 1)).published().build());
        Challenge fresh = save(aChallenge(agri).titled("Fresh").withDeadline(LocalDate.of(2097, 1, 1)).published().build());
        createdAt(old, "2027-01-01T00:00:00Z");
        createdAt(mid, "2027-02-01T00:00:00Z");
        createdAt(fresh, "2027-03-01T00:00:00Z");

        list().andExpect(jsonPath("$.content[*].title", contains("Fresh", "Mid", "Old")));
        list("sort", "newest").andExpect(jsonPath("$.content[*].title", contains("Fresh", "Mid", "Old")));
        list("sort", "deadline").andExpect(jsonPath("$.content[*].title", contains("Fresh", "Mid", "Old")));
        // the two orders really differ: make the oldest the one with the nearest deadline
        jdbc.update("UPDATE corporate_challenge SET deadline = '2090-01-01' WHERE title = 'Old'");
        list("sort", "deadline").andExpect(jsonPath("$.content[*].title", contains("Old", "Fresh", "Mid")));
        list("sort", "newest").andExpect(jsonPath("$.content[*].title", contains("Fresh", "Mid", "Old")));
    }

    @Test
    void anotherSortValue_is400() throws Exception {
        list("sort", "title").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PAGE_REQUEST"))
                .andExpect(jsonPath("$.errors[0].field").value("sort"));
        list("sort", "createdAt,desc").andExpect(status().isBadRequest());
        list("sort", "NEWEST").andExpect(status().isBadRequest()); // exact keywords only
    }

    @Test
    void paging_splitsTheResults_andRejectsBadValues() throws Exception {
        for (int i = 1; i <= 5; i++) {
            save(aChallenge(agri).titled("C" + i).published().build());
        }

        list("size", "2", "page", "0").andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalElements").value(5)).andExpect(jsonPath("$.totalPages").value(3));
        list("size", "2", "page", "2").andExpect(jsonPath("$.content", hasSize(1)));
        list("size", "2", "page", "9").andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(0)));
        list("size", "51").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PAGE_REQUEST"));
        list("size", "0").andExpect(status().isBadRequest());
        list("page", "-1").andExpect(status().isBadRequest());
        list("size", "many").andExpect(status().isBadRequest());
    }

    @Test
    void paging_neverRepeatsOrSkipsACard_evenWhenCreationTimesAreEqual() throws Exception {
        for (int i = 1; i <= 6; i++) {
            save(aChallenge(agri).titled("C" + i).published().build());
        }
        jdbc.update("UPDATE corporate_challenge SET created_at = '2027-01-01T00:00:00Z'"); // all equal

        List<String> seen = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            String body = list("size", "2", "page", String.valueOf(page)).andReturn().getResponse().getContentAsString();
            json.readTree(body).get("content").forEach(card -> seen.add(card.get("id").asText()));
        }
        assertThat(seen).hasSize(6).doesNotHaveDuplicates();
    }

    @Test
    void badFilterValues_are400() throws Exception {
        list("sectorId", "not-a-uuid").andExpect(status().isBadRequest());
        list("status", "PAUSED").andExpect(status().isBadRequest());
    }

    // ---- themes ----------------------------------------------------------------------------------

    @Test
    void themes_areTheDistinctThemesOfPublishedChallenges_alphabetical() throws Exception {
        save(aChallenge(agri).onTheme("Sustainability").published().build());
        save(aChallenge(agri).onTheme("Sustainability").published().closed().build());
        save(aChallenge(agri).onTheme("Payments").published().build());
        save(aChallenge(agri).onTheme("Secret draft theme").build()); // a draft's theme must not leak

        mockMvc.perform(get(URL + "/themes").header(HttpHeaders.AUTHORIZATION, founder))
                .andExpect(status().isOk()).andExpect(jsonPath("$", contains("Payments", "Sustainability")));
    }

    // ---- who may call it -------------------------------------------------------------------------

    @Test
    void anonymousIs401_andAnUnonboardedFounderIs403() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(URL + "/themes")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, auth.newNotOnboardedFounderBearer()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ONBOARDING_REQUIRED"));
    }
}
