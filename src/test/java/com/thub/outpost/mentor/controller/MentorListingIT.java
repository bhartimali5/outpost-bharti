package com.thub.outpost.mentor.controller;

import static com.thub.outpost.support.MentorBuilder.aMentor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.lookup.repository.StageRepository;
import com.thub.outpost.mentor.dto.MentorFilter;
import com.thub.outpost.mentor.entity.ExpertiseTag;
import com.thub.outpost.mentor.entity.MentorStatus;
import com.thub.outpost.mentor.repository.ExpertiseTagRepository;
import com.thub.outpost.mentor.repository.MentorRepository;
import com.thub.outpost.mentor.service.MentorQueryService;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** OP-038: the founder mentor listing through the real security chain and a real Postgres. */
class MentorListingIT extends AbstractIntegrationTest {

    private static final String URL = "/api/v1/mentors";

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
    StageRepository stages;
    @Autowired
    SectorRepository sectors;
    @Autowired
    MentorQueryService service;
    @Autowired
    SessionFactory sessionFactory;

    ExpertiseTag pricing;
    ExpertiseTag fundraising;
    ExpertiseTag hiring;
    Stage idea;
    Stage growth;
    Sector agri;
    Sector fin;
    String founder;

    @BeforeEach
    void setUp() {
        cleaner.clean("mentor", "expertise_tag", "founder");
        pricing = tags.save(new ExpertiseTag("Pricing"));
        fundraising = tags.save(new ExpertiseTag("Fundraising"));
        hiring = tags.save(new ExpertiseTag("Hiring"));
        List<Stage> activeStages = stages.findByActiveTrueOrderBySortOrderAscNameAsc();
        idea = activeStages.get(0);
        growth = activeStages.get(3);
        List<Sector> activeSectors = sectors.findByActiveTrueOrderBySortOrderAscNameAsc();
        agri = activeSectors.get(0);
        fin = activeSectors.get(1);
        founder = auth.newFounderBearer();
    }

    private ResultActions list(String... params) throws Exception {
        MockHttpServletRequestBuilder request = get(URL).header(HttpHeaders.AUTHORIZATION, founder);
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return mockMvc.perform(request);
    }

    private void save(com.thub.outpost.mentor.entity.Mentor mentor) {
        mentors.saveAndFlush(mentor);
    }

    // ---- who is listed ---------------------------------------------------------------------------

    @Test
    void onlyPublishedAndApprovedMentors_areListed() throws Exception {
        save(aMentor().named("Visible").published().build());
        save(aMentor().named("Pending").build());
        save(aMentor().named("Rejected").withStatus(MentorStatus.REJECTED).build());
        save(aMentor().named("Approved but unpublished").approved().build());

        list().andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[*].name", contains("Visible")));
    }

    @Test
    void aCard_hasExactlyTheCardFields_withTheTagsAlphabetical() throws Exception {
        save(aMentor().named("Asha Rao").withHeadline("CTO at Acme").withPhoto("https://cdn.example/asha.png")
                .withBio("A long bio").withCalcomUrl("https://cal.com/asha")
                .withTags(pricing, hiring, fundraising).published().build());

        list().andExpect(jsonPath("$.content[0].id").isNotEmpty())
                .andExpect(jsonPath("$.content[0].name").value("Asha Rao"))
                .andExpect(jsonPath("$.content[0].photoUrl").value("https://cdn.example/asha.png"))
                .andExpect(jsonPath("$.content[0].headline").value("CTO at Acme"))
                .andExpect(jsonPath("$.content[0].expertise", contains("Fundraising", "Hiring", "Pricing")))
                // nothing internal or heavy on a card
                .andExpect(jsonPath("$.content[0].bio").doesNotExist())
                .andExpect(jsonPath("$.content[0].calcomUrl").doesNotExist())
                .andExpect(jsonPath("$.content[0].bookingUrl").doesNotExist())
                .andExpect(jsonPath("$.content[0].status").doesNotExist())
                .andExpect(jsonPath("$.content[0].published").doesNotExist());
    }

    @Test
    void aMentorWithoutTags_hasAnEmptyExpertiseList_notNull() throws Exception {
        save(aMentor().named("No tags").published().build());

        list().andExpect(jsonPath("$.content[0].expertise", hasSize(0)));
    }

    @Test
    void nothingMatching_is200WithAnEmptyPage_neverA404() throws Exception {
        list().andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0)).andExpect(jsonPath("$.totalPages").value(0));
    }

    // ---- expertise -------------------------------------------------------------------------------

    @Test
    void aSingleTag_listsOnlyMentorsWithIt() throws Exception {
        save(aMentor().named("Pricing person").withTags(pricing).published().build());
        save(aMentor().named("Money person").withTags(fundraising).published().build());
        save(aMentor().named("Both").withTags(pricing, fundraising).published().build());

        list("expertise", "Pricing").andExpect(jsonPath("$.content[*].name", contains("Both", "Pricing person")));
    }

    @Test
    void twoTags_meanAnyOfThem_andAMentorWithBothIsListedOnce() throws Exception {
        save(aMentor().named("Pricing person").withTags(pricing).published().build());
        save(aMentor().named("Money person").withTags(fundraising).published().build());
        save(aMentor().named("Both").withTags(pricing, fundraising).published().build());
        save(aMentor().named("Hiring person").withTags(hiring).published().build());

        list("expertise", "Pricing", "expertise", "Fundraising").andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[*].name", contains("Both", "Money person", "Pricing person")));
    }

    @Test
    void theExpertiseFilter_ignoresCase_andAnUnknownTagMatchesNothing() throws Exception {
        save(aMentor().named("Pricing person").withTags(pricing).published().build());

        list("expertise", "pRiCiNg").andExpect(jsonPath("$.totalElements").value(1));
        list("expertise", "No such tag").andExpect(jsonPath("$.totalElements").value(0));
        list("expertise", "No such tag", "expertise", "Pricing").andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void aMentorsOtherTags_stillShowOnTheCard_whenFilteredByOne() throws Exception {
        save(aMentor().named("Both").withTags(pricing, fundraising).published().build());

        list("expertise", "Pricing").andExpect(jsonPath("$.content[0].expertise", contains("Fundraising", "Pricing")));
    }

    @Test
    void aBlankExpertiseValue_isIgnored() throws Exception {
        save(aMentor().named("A").published().build());

        list("expertise", "  ").andExpect(jsonPath("$.totalElements").value(1));
    }

    // ---- stage, sector ---------------------------------------------------------------------------

    @Test
    void stageAndSector_filterByTheMentorsFocus_andAMentorWithoutOneNeverMatches() throws Exception {
        save(aMentor().named("Idea agri").forStage(idea).forSector(agri).published().build());
        save(aMentor().named("Growth fin").forStage(growth).forSector(fin).published().build());
        save(aMentor().named("No focus").published().build());

        list("stageId", idea.getId().toString()).andExpect(jsonPath("$.content[*].name", contains("Idea agri")));
        list("sectorId", fin.getId().toString()).andExpect(jsonPath("$.content[*].name", contains("Growth fin")));
        list("stageId", growth.getId().toString(), "sectorId", agri.getId().toString())
                .andExpect(jsonPath("$.totalElements").value(0));
        list().andExpect(jsonPath("$.totalElements").value(3)); // no filter: "No focus" is listed
    }

    // ---- keyword ---------------------------------------------------------------------------------

    @Test
    void q_matchesTheName_theHeadline_andTheTagNames_ignoringCase() throws Exception {
        save(aMentor().named("Asha Rao").withHeadline("Partner at VC").published().build());
        save(aMentor().named("Ravi").withHeadline("Head of Growth at ASHARAO Labs").published().build());
        save(aMentor().named("Meera").withHeadline("Founder").withTags(tags.save(new ExpertiseTag("Ashanti design")))
                .published().build());
        save(aMentor().named("Other").withHeadline("Engineer").withTags(pricing).published().build());

        list("q", "asha").andExpect(jsonPath("$.content[*].name", containsInAnyOrder("Asha Rao", "Ravi", "Meera")));
        list("q", "PRICING").andExpect(jsonPath("$.content[*].name", contains("Other"))); // a tag name
        list("q", "  vc  ").andExpect(jsonPath("$.content[*].name", contains("Asha Rao"))); // trimmed, a headline
        list("q", "   ").andExpect(jsonPath("$.totalElements").value(4)); // blank = no search
    }

    @Test
    void q_findsAMentorOncePerMentor_evenWhenSeveralTagsMatch() throws Exception {
        save(aMentor().named("Tagged").withTags(tags.save(new ExpertiseTag("Product design")),
                tags.save(new ExpertiseTag("Product strategy")), pricing).published().build());

        list("q", "product").andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content", hasSize(1)));
    }

    @Test
    void q_treatsPercentAndUnderscoreAsLiterals() throws Exception {
        save(aMentor().named("Save 100% club").published().build());
        save(aMentor().named("Save 100 club").published().build());
        save(aMentor().named("snake_case").published().build());
        save(aMentor().named("snakeXcase").published().build());

        list("q", "100%").andExpect(jsonPath("$.content[*].name", contains("Save 100% club")));
        list("q", "snake_case").andExpect(jsonPath("$.content[*].name", contains("snake_case")));
    }

    @Test
    void filters_combineWithAnd() throws Exception {
        save(aMentor().named("Match").withTags(pricing).forStage(idea).forSector(agri).published().build());
        save(aMentor().named("Wrong stage").withTags(pricing).forStage(growth).forSector(agri).published().build());
        save(aMentor().named("Wrong tag").withTags(hiring).forStage(idea).forSector(agri).published().build());

        list("expertise", "Pricing", "stageId", idea.getId().toString(), "sectorId", agri.getId().toString(),
                "q", "match").andExpect(jsonPath("$.content[*].name", contains("Match")));
    }

    // ---- paging ----------------------------------------------------------------------------------

    @Test
    void paging_isAlphabetical_splitsTheResults_andRejectsBadValues() throws Exception {
        for (String name : List.of("Echo", "Alpha", "Delta", "Bravo", "Charlie")) {
            save(aMentor().named(name).published().build());
        }

        list("size", "2", "page", "0").andExpect(jsonPath("$.content[*].name", contains("Alpha", "Bravo")))
                .andExpect(jsonPath("$.totalElements").value(5)).andExpect(jsonPath("$.totalPages").value(3));
        list("size", "2", "page", "2").andExpect(jsonPath("$.content[*].name", contains("Echo")));
        list("size", "2", "page", "9").andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(0)));
        list("size", "51").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PAGE_REQUEST"));
        list("size", "0").andExpect(status().isBadRequest());
        list("page", "-1").andExpect(status().isBadRequest());
        list("size", "many").andExpect(status().isBadRequest());
        list("stageId", "not-a-uuid").andExpect(status().isBadRequest());
    }

    @Test
    void paging_withSeveralTagsPerMentor_neverRepeatsOrSkipsAMentor_andTheTotalIsExact() throws Exception {
        List<ExpertiseTag> five = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            five.add(tags.save(new ExpertiseTag("Tag " + i)));
        }
        for (int i = 1; i <= 7; i++) {
            save(aMentor().named("Mentor " + i).withTags(five.toArray(new ExpertiseTag[0])).published().build());
        }

        List<String> seen = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            String body = list("expertise", "Tag 1", "expertise", "Tag 2", "expertise", "Tag 3", "size", "3",
                    "page", String.valueOf(page)).andExpect(jsonPath("$.totalElements").value(7))
                    .andReturn().getResponse().getContentAsString();
            json.readTree(body).get("content").forEach(card -> seen.add(card.get("id").asText()));
        }
        assertThat(seen).hasSize(7).doesNotHaveDuplicates();
    }

    // ---- the number of SQL statements ------------------------------------------------------------

    @Test
    void aPageOf20Mentors_withTagsEach_runsAtMostTwoSelects_pageAndCount() {
        for (int i = 1; i <= 25; i++) {
            save(aMentor().named(String.format("Mentor %02d", i)).withTags(pricing, fundraising, hiring)
                    .published().build());
        }
        Statistics stats = sessionFactory.getStatistics();
        stats.clear();

        var page = service.list(new MentorFilter(List.of("Pricing", "Hiring"), null, null, "mentor"), 0, 20);

        assertThat(page.content()).hasSize(20);
        assertThat(page.totalElements()).isEqualTo(25);
        assertThat(page.content().get(0).expertise()).containsExactly("Fundraising", "Hiring", "Pricing");
        assertThat(stats.getPrepareStatementCount())
                .as("SQL statements for one page of 20 mentors with 3 tags each (page + count, no query per mentor)")
                .isLessThanOrEqualTo(2);
    }

    // ---- documentation ---------------------------------------------------------------------------

    @Test
    void theListing_isDocumented_withItsFiltersAsSeparateParameters_andARepeatableExpertise() throws Exception {
        String op = "$.paths['/api/v1/mentors'].get";

        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath(op + ".tags", org.hamcrest.Matchers.hasItem("Mentors")))
                .andExpect(jsonPath(op + ".summary", org.hamcrest.Matchers.matchesPattern("[^\\n]{1,120}")))
                .andExpect(jsonPath(op + ".parameters[*].name", org.hamcrest.Matchers.hasItems(
                        "expertise", "stageId", "sectorId", "q", "page", "size")))
                .andExpect(jsonPath(op + ".parameters[?(@.name == 'expertise')].schema.type",
                        org.hamcrest.Matchers.contains("array")));
    }

    // ---- who may call it -------------------------------------------------------------------------

    @Test
    void anonymousIs401_andAnUnonboardedFounderIs403() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, auth.newNotOnboardedFounderBearer()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ONBOARDING_REQUIRED"));
        assertThat(MediaType.APPLICATION_JSON).isNotNull();
    }
}
