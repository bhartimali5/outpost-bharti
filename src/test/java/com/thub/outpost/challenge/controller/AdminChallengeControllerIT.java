package com.thub.outpost.challenge.controller;

import static com.thub.outpost.support.ChallengeBuilder.aChallenge;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.challenge.entity.Challenge;
import com.thub.outpost.challenge.entity.ChallengeStatus;
import com.thub.outpost.challenge.repository.ChallengeRepository;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.AdminMvc;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.time.Clock;
import java.time.LocalDate;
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

/** OP-031: admin challenges CRUD, publish/unpublish/close, the deadline and detail rules. Sent as an admin. */
class AdminChallengeControllerIT extends AbstractIntegrationTest {

    private static final String BASE = "/api/v1/admin/challenges";

    @Autowired
    WebApplicationContext context;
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
    @Autowired
    Clock clock;

    MockMvc mockMvc;
    Sector sector;
    Sector otherSector;
    LocalDate today;

    @BeforeEach
    void setUp() {
        cleaner.clean("corporate_challenge", "founder");
        jdbc.update("UPDATE sector SET active = true");
        mockMvc = AdminMvc.build(context, auth.newAdminBearer());
        List<Sector> active = sectors.findByActiveTrueOrderBySortOrderAscNameAsc();
        sector = active.get(0);
        otherSector = active.get(1);
        today = LocalDate.now(clock);
    }

    private Map<String, Object> body(String title) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("corporateName", "  Tata Steel  ");
        body.put("corporateLogoUrl", "https://tata.example/logo.png");
        body.put("title", title);
        body.put("sectorId", sector.getId().toString());
        body.put("theme", "Sustainability");
        body.put("deadline", today.plusMonths(2).toString());
        body.put("applyUrl", "https://tata.example/apply");
        return body;
    }

    private Map<String, Object> withDetail(Map<String, Object> body) {
        body.put("problemStatement", "Spoilage in the cold chain is 20%");
        body.put("lookingFor", "A low-cost sensor");
        body.put("eligibility", "Registered startups");
        body.put("timeline", "12 weeks");
        body.put("offerType", "PILOT");
        return body;
    }

    private ResultActions create(Object body) throws Exception {
        return mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions replace(Object id, Object body) throws Exception {
        return mockMvc.perform(put(BASE + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private String createdId(Map<String, Object> body) throws Exception {
        return json.readTree(create(body).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString()).get("id").asText();
    }

    // ---- create ----------------------------------------------------------------------------------

    @Test
    void create_returns201WithLocation_asAnOpenDraftWithoutDetail() throws Exception {
        create(body("Cut cold-chain losses")).andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/v1/admin/challenges/")))
                .andExpect(jsonPath("$.corporateName").value("Tata Steel")) // trimmed
                .andExpect(jsonPath("$.title").value("Cut cold-chain losses"))
                .andExpect(jsonPath("$.sector.id").value(sector.getId().toString()))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.published").value(false))
                .andExpect(jsonPath("$.hasDetail").value(false))
                .andExpect(jsonPath("$.problemStatement").value((Object) null));
        assertThat(challenges.count()).isEqualTo(1);
    }

    @Test
    void create_withTheDetailSection_setsHasDetail() throws Exception {
        create(withDetail(body("With detail"))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.hasDetail").value(true))
                .andExpect(jsonPath("$.problemStatement").value("Spoilage in the cold chain is 20%"))
                .andExpect(jsonPath("$.lookingFor").value("A low-cost sensor"))
                .andExpect(jsonPath("$.offerType").value("PILOT"));
    }

    @Test
    void create_withADeadlineInThePast_is400_butTodayIsAccepted() throws Exception {
        Map<String, Object> yesterday = body("Yesterday");
        yesterday.put("deadline", today.minusDays(1).toString());
        create(yesterday).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[?(@.field == 'deadline')]").isNotEmpty());
        assertThat(challenges.count()).isZero();

        Map<String, Object> todays = body("Today");
        todays.put("deadline", today.toString());
        create(todays).andExpect(status().isCreated());
    }

    @Test
    void create_withHalfADetailSection_is400_inEitherDirection() throws Exception {
        Map<String, Object> onlyProblem = body("Only problem");
        onlyProblem.put("problemStatement", "A problem");
        create(onlyProblem).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'lookingFor')]").isNotEmpty());

        Map<String, Object> onlyLooking = body("Only looking");
        onlyLooking.put("lookingFor", "Something");
        create(onlyLooking).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'problemStatement')]").isNotEmpty());

        Map<String, Object> blankProblem = body("Blank problem");
        blankProblem.put("problemStatement", "   ");
        blankProblem.put("lookingFor", "Something");
        create(blankProblem).andExpect(status().isBadRequest()); // blank counts as not given
        assertThat(challenges.count()).isZero();
    }

    @Test
    void create_reportsEveryProblemAtOnce() throws Exception {
        Map<String, Object> bad = body("Bad");
        bad.put("deadline", today.minusDays(5).toString());
        bad.put("sectorId", UUID.randomUUID().toString());
        bad.put("lookingFor", "Only this");

        create(bad).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'deadline')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'sectorId')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'problemStatement')]").isNotEmpty());
    }

    @Test
    void create_withAnUnknownOrDeactivatedSector_is400() throws Exception {
        Map<String, Object> unknown = body("Unknown sector");
        unknown.put("sectorId", UUID.randomUUID().toString());
        create(unknown).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'sectorId')]").isNotEmpty());

        jdbc.update("UPDATE sector SET active = false WHERE id = ?", sector.getId());
        create(body("Deactivated sector")).andExpect(status().isBadRequest());
    }

    @Test
    void create_requiredFieldsAndFormats_are400() throws Exception {
        Map<String, Object> missing = body("Missing");
        for (String field : List.of("corporateName", "title", "theme", "deadline", "applyUrl", "sectorId")) {
            missing.remove(field);
        }
        create(missing).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(6));

        Map<String, Object> badUrl = body("Bad url");
        badUrl.put("applyUrl", "not a url");
        badUrl.put("corporateLogoUrl", "ftp://x.example");
        create(badUrl).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'applyUrl')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'corporateLogoUrl')]").isNotEmpty());

        Map<String, Object> badEnum = body("Bad enum");
        badEnum.put("offerType", "GIFT");
        create(badEnum).andExpect(status().isBadRequest());
        Map<String, Object> badDate = body("Bad date");
        badDate.put("deadline", "soon");
        create(badDate).andExpect(status().isBadRequest());
        assertThat(challenges.count()).isZero();
    }

    // ---- update ----------------------------------------------------------------------------------

    @Test
    void put_isAFullReplace_clearsALeftOutDetail_andKeepsPublished() throws Exception {
        String id = createdId(withDetail(body("Original")));
        mockMvc.perform(post(BASE + "/" + id + "/publish")).andExpect(status().isOk());

        replace(id, body("Renamed")).andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Renamed"))
                .andExpect(jsonPath("$.hasDetail").value(false))
                .andExpect(jsonPath("$.problemStatement").value((Object) null))
                .andExpect(jsonPath("$.offerType").value((Object) null))
                .andExpect(jsonPath("$.published").value(true));
    }

    @Test
    void put_canChangeTheSectorAndTheDeadline_ofAnOpenChallenge() throws Exception {
        String id = createdId(body("Open one"));
        Map<String, Object> changed = body("Open one");
        changed.put("sectorId", otherSector.getId().toString());
        changed.put("deadline", today.plusYears(1).toString());

        replace(id, changed).andExpect(status().isOk())
                .andExpect(jsonPath("$.sector.id").value(otherSector.getId().toString()))
                .andExpect(jsonPath("$.deadline").value(today.plusYears(1).toString()))
                .andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void put_toANewDeadlineInThePast_is400_butAnUnchangedPastDeadlineIsFine() throws Exception {
        Challenge stale = challenges.save(aChallenge(sector).withDeadline(today.minusDays(3)).build());
        Map<String, Object> sameDeadline = body("Fixed typo");
        sameDeadline.put("deadline", today.minusDays(3).toString());
        replace(stale.getId(), sameDeadline).andExpect(status().isOk()); // other fields can still be fixed

        Map<String, Object> otherPastDeadline = body("Fixed typo");
        otherPastDeadline.put("deadline", today.minusDays(1).toString());
        replace(stale.getId(), otherPastDeadline).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'deadline')]").isNotEmpty());
    }

    @Test
    void put_keepsTheSectorEvenAfterItWasDeactivated() throws Exception {
        String id = createdId(body("Keeps sector"));
        jdbc.update("UPDATE sector SET active = false WHERE id = ?", sector.getId());

        replace(id, body("Keeps sector, new title")).andExpect(status().isOk())
                .andExpect(jsonPath("$.sector.id").value(sector.getId().toString()));
    }

    @Test
    void put_canAddTheDetailSectionLater_andHasDetailTurnsTrue() throws Exception {
        String id = createdId(body("No detail yet"));
        mockMvc.perform(get(BASE + "/" + id)).andExpect(jsonPath("$.hasDetail").value(false));

        replace(id, withDetail(body("No detail yet"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.hasDetail").value(true))
                .andExpect(jsonPath("$.problemStatement").value("Spoilage in the cold chain is 20%"));
    }

    @Test
    void put_toADeactivatedSector_is400_andNothingChanges() throws Exception {
        String id = createdId(body("Stays put"));
        jdbc.update("UPDATE sector SET active = false WHERE id = ?", otherSector.getId());
        Map<String, Object> toInactive = body("Stays put");
        toInactive.put("sectorId", otherSector.getId().toString());

        replace(id, toInactive).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'sectorId')]").isNotEmpty());

        mockMvc.perform(get(BASE + "/" + id)).andExpect(jsonPath("$.sector.id").value(sector.getId().toString()));
    }

    @Test
    void put_withBlankOptionalFields_clearsThem() throws Exception {
        String id = createdId(withDetail(body("Has everything")));
        Map<String, Object> blanked = body("Has everything");
        blanked.put("corporateLogoUrl", "   ");
        blanked.put("eligibility", "");

        replace(id, blanked).andExpect(status().isOk())
                .andExpect(jsonPath("$.corporateLogoUrl").value((Object) null))
                .andExpect(jsonPath("$.eligibility").value((Object) null))
                .andExpect(jsonPath("$.hasDetail").value(false));
    }

    @Test
    void list_sortsByDeadline_andRejectsAnEntityFieldThatIsNotWhitelisted() throws Exception {
        challenges.save(aChallenge(sector).titled("Later").withDeadline(today.plusDays(9)).build());
        challenges.save(aChallenge(sector).titled("Sooner").withDeadline(today.plusDays(2)).build());

        mockMvc.perform(get(BASE).param("sort", "deadline,asc"))
                .andExpect(jsonPath("$.content[*].title", contains("Sooner", "Later")));
        mockMvc.perform(get(BASE).param("sort", "applyUrl")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PAGE_REQUEST"));
    }

    @Test
    void unpublishingADraft_isHarmless_andPublishingAClosedChallengeKeepsItClosed() throws Exception {
        String id = createdId(body("Odd order"));
        mockMvc.perform(post(BASE + "/" + id + "/unpublish")).andExpect(jsonPath("$.published").value(false));
        mockMvc.perform(post(BASE + "/" + id + "/close")).andExpect(status().isOk());

        mockMvc.perform(post(BASE + "/" + id + "/publish")).andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(true)).andExpect(jsonPath("$.status").value("CLOSED"));
    }

    // ---- close -----------------------------------------------------------------------------------

    @Test
    void close_setsClosed_isSafeToRepeat_andDoesNotTouchPublished() throws Exception {
        String id = createdId(body("To close"));
        mockMvc.perform(post(BASE + "/" + id + "/publish")).andExpect(status().isOk());

        mockMvc.perform(post(BASE + "/" + id + "/close")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED")).andExpect(jsonPath("$.published").value(true));
        mockMvc.perform(post(BASE + "/" + id + "/close")).andExpect(jsonPath("$.status").value("CLOSED"));
    }

    @Test
    void aClosedChallenge_cannotBeReopenedThroughAnEdit_is409() throws Exception {
        String id = createdId(body("To close"));
        mockMvc.perform(post(BASE + "/" + id + "/close")).andExpect(status().isOk());

        Map<String, Object> reopen = body("To close");
        reopen.put("status", "OPEN");
        replace(id, reopen).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHALLENGE_CLOSED"));

        mockMvc.perform(get(BASE + "/" + id)).andExpect(jsonPath("$.status").value("CLOSED"));
    }

    @Test
    void anEditWithoutAStatus_keepsAClosedChallengeClosed_evenWithANewDeadline() throws Exception {
        String id = createdId(body("To close"));
        mockMvc.perform(post(BASE + "/" + id + "/close")).andExpect(status().isOk());

        Map<String, Object> edit = body("Fixed title");
        edit.put("deadline", today.plusYears(1).toString());
        replace(id, edit).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.title").value("Fixed title"));
    }

    @Test
    void anEditCanCloseAnOpenChallenge_andOpenStaysOpen() throws Exception {
        String id = createdId(body("Edit closes"));
        Map<String, Object> stillOpen = body("Edit closes");
        stillOpen.put("status", "OPEN");
        replace(id, stillOpen).andExpect(jsonPath("$.status").value("OPEN"));

        Map<String, Object> close = body("Edit closes");
        close.put("status", "CLOSED");
        replace(id, close).andExpect(jsonPath("$.status").value("CLOSED"));
    }

    // ---- publish ---------------------------------------------------------------------------------

    @Test
    void publishAndUnpublish_toggleTheFlag_andAreSafeToRepeat() throws Exception {
        String id = createdId(body("Publish me"));

        mockMvc.perform(post(BASE + "/" + id + "/publish")).andExpect(jsonPath("$.published").value(true));
        mockMvc.perform(post(BASE + "/" + id + "/publish")).andExpect(jsonPath("$.published").value(true));
        mockMvc.perform(post(BASE + "/" + id + "/unpublish")).andExpect(jsonPath("$.published").value(false));
        mockMvc.perform(post(BASE + "/" + id + "/unpublish")).andExpect(jsonPath("$.published").value(false));
    }

    // ---- list, get, delete -----------------------------------------------------------------------

    @Test
    void list_showsEverything_andFiltersByStatusAndPublished() throws Exception {
        challenges.save(aChallenge(sector).titled("Open draft").build());
        challenges.save(aChallenge(sector).titled("Open live").published().build());
        challenges.save(aChallenge(sector).titled("Closed live").published().closed().build());

        mockMvc.perform(get(BASE)).andExpect(jsonPath("$.totalElements").value(3));
        mockMvc.perform(get(BASE).param("status", "CLOSED"))
                .andExpect(jsonPath("$.content[*].title", contains("Closed live")));
        mockMvc.perform(get(BASE).param("published", "true"))
                .andExpect(jsonPath("$.content[*].title", containsInAnyOrder("Open live", "Closed live")));
        mockMvc.perform(get(BASE).param("status", "OPEN").param("published", "false"))
                .andExpect(jsonPath("$.content[*].title", contains("Open draft")));
        mockMvc.perform(get(BASE).param("status", "BOGUS")).andExpect(status().isBadRequest());
        mockMvc.perform(get(BASE).param("published", "maybe")).andExpect(status().isBadRequest());
    }

    @Test
    void list_followsThePagingRules() throws Exception {
        challenges.save(aChallenge(sector).titled("B").build());
        challenges.save(aChallenge(sector).titled("A").build());

        mockMvc.perform(get(BASE).param("sort", "title,asc"))
                .andExpect(jsonPath("$.content[*].title", contains("A", "B")));
        mockMvc.perform(get(BASE).param("size", "1").param("page", "1"))
                .andExpect(jsonPath("$.content.length()").value(1)).andExpect(jsonPath("$.totalPages").value(2));
        mockMvc.perform(get(BASE).param("size", "51")).andExpect(status().isBadRequest());
        mockMvc.perform(get(BASE).param("sort", "evil")).andExpect(status().isBadRequest());
    }

    @Test
    void delete_removesTheChallenge_andAnUnknownIdIs404() throws Exception {
        String id = createdId(body("Delete me"));

        mockMvc.perform(delete(BASE + "/" + id)).andExpect(status().isNoContent());

        assertThat(challenges.count()).isZero();
        mockMvc.perform(get(BASE + "/" + id)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CHALLENGE_NOT_FOUND"));
        mockMvc.perform(delete(BASE + "/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void unknownAndMalformedIds_are404And400_onEveryEndpoint() throws Exception {
        String missing = UUID.randomUUID().toString();
        replace(missing, body("X")).andExpect(status().isNotFound());
        mockMvc.perform(post(BASE + "/" + missing + "/publish")).andExpect(status().isNotFound());
        mockMvc.perform(post(BASE + "/" + missing + "/unpublish")).andExpect(status().isNotFound());
        mockMvc.perform(post(BASE + "/" + missing + "/close")).andExpect(status().isNotFound());
        mockMvc.perform(get(BASE + "/not-a-uuid")).andExpect(status().isBadRequest());
    }

    // ---- who may call it -------------------------------------------------------------------------

    @Test
    void anonymousIs401_andAFounderIs403() throws Exception {
        mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, "")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, auth.newFounderBearer()))
                .andExpect(status().isForbidden());
        assertThat(ChallengeStatus.values()).hasSize(2);
    }
}
