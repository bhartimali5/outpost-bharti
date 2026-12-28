package com.thub.outpost.challenge.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.challenge.job.ChallengeAutoCloseJob;
import com.thub.outpost.challenge.repository.ChallengeRepository;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.AdminMvc;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.context.WebApplicationContext;

/**
 * OP-035: one challenge's whole life, admin and founder side by side, against the real security chain and Postgres:
 * created as a draft, published, closed by the auto-close job when its deadline passes, edited, unpublished, deleted.
 * The job is built with a clock moved forward in time (the real job's schedule is off in the test profile).
 */
class ChallengeLifecycleIT extends AbstractIntegrationTest {

    private static final String ADMIN = "/api/v1/admin/challenges";
    private static final String FOUNDER = "/api/v1/challenges";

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
    Clock clock;
    @Autowired
    MockMvc founderMvc;

    MockMvc adminMvc;
    String founder;
    LocalDate today;

    @BeforeEach
    void setUp() {
        cleaner.clean("corporate_challenge", "founder");
        adminMvc = AdminMvc.build(context, auth.newAdminBearer());
        founder = auth.newFounderBearer();
        today = LocalDate.now(clock);
    }

    private ResultActions asFounder(String path) throws Exception {
        return founderMvc.perform(get(FOUNDER + path).header(HttpHeaders.AUTHORIZATION, founder));
    }

    private Map<String, Object> body(String title, LocalDate deadline) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("corporateName", "Tata Steel");
        body.put("title", title);
        body.put("sectorId", sectors.findByActiveTrueOrderBySortOrderAscNameAsc().get(0).getId().toString());
        body.put("theme", "Sustainability");
        body.put("deadline", deadline.toString());
        body.put("applyUrl", "https://tata.example/apply");
        body.put("problemStatement", "Spoilage in the cold chain is 20%");
        body.put("lookingFor", "A low-cost sensor");
        return body;
    }

    @Test
    void aChallenge_goesFromDraftToPublishedToClosedToHiddenToGone() throws Exception {
        // 1. created: a draft nobody but the admin can see
        String created = adminMvc.perform(post(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body("Cut cold-chain losses", today.plusDays(3)))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = json.readTree(created).get("id").asText();
        asFounder("").andExpect(jsonPath("$.content", hasSize(0)));
        asFounder("/" + id).andExpect(status().isNotFound());
        asFounder("/" + id + "/apply").andExpect(status().isNotFound());

        // 2. published: it appears, open, with the detail section
        adminMvc.perform(post(ADMIN + "/" + id + "/publish")).andExpect(status().isOk());
        asFounder("").andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].status").value("OPEN"))
                .andExpect(jsonPath("$.content[0].hasDetail").value(true));
        asFounder("/" + id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.problemStatement").value("Spoilage in the cold chain is 20%"));
        asFounder("/themes").andExpect(jsonPath("$[0]").value("Sustainability"));

        // 3. the deadline passes: the job runs "four days from now" and closes it. It stays listed, marked closed.
        Clock later = Clock.fixed(today.plusDays(4).atTime(0, 30).atZone(ZoneId.of("Asia/Kolkata")).toInstant(),
                ZoneId.of("Asia/Kolkata"));
        org.assertj.core.api.Assertions.assertThat(new ChallengeAutoCloseJob(challenges, later).closeOverdueChallenges())
                .isEqualTo(1);
        asFounder("").andExpect(jsonPath("$.content", hasSize(1))).andExpect(jsonPath("$.content[0].status").value("CLOSED"));
        asFounder("?status=OPEN").andExpect(jsonPath("$.content", hasSize(0)));
        asFounder("?status=CLOSED").andExpect(jsonPath("$.content", hasSize(1)));
        asFounder("/" + id).andExpect(jsonPath("$.status").value("CLOSED"));
        asFounder("/" + id + "/apply").andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.applyUrl").value("https://tata.example/apply"));

        // 4. an admin edit fixes the title but cannot reopen it
        Map<String, Object> edit = body("Cut cold-chain losses (updated)", today.plusDays(3));
        adminMvc.perform(put(ADMIN + "/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(edit)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"));
        edit.put("status", "OPEN");
        adminMvc.perform(put(ADMIN + "/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(edit)))
                .andExpect(status().isConflict());
        asFounder("/" + id).andExpect(jsonPath("$.title").value("Cut cold-chain losses (updated)"))
                .andExpect(jsonPath("$.status").value("CLOSED"));

        // 5. unpublished: gone from the founder side, still there for the admin
        adminMvc.perform(post(ADMIN + "/" + id + "/unpublish")).andExpect(status().isOk());
        asFounder("").andExpect(jsonPath("$.content", hasSize(0)));
        asFounder("/" + id).andExpect(status().isNotFound());
        asFounder("/themes").andExpect(jsonPath("$", hasSize(0)));
        adminMvc.perform(get(ADMIN + "/" + id)).andExpect(status().isOk());

        // 6. deleted: gone for everyone
        adminMvc.perform(delete(ADMIN + "/" + id)).andExpect(status().isNoContent());
        adminMvc.perform(get(ADMIN + "/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void anAdminClosingByHand_showsUpOnTheFounderSideImmediately() throws Exception {
        String id = json.readTree(adminMvc.perform(post(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body("Close me", today.plusMonths(1)))))
                .andReturn().getResponse().getContentAsString()).get("id").asText();
        adminMvc.perform(post(ADMIN + "/" + id + "/publish")).andExpect(status().isOk());
        asFounder("/" + id).andExpect(jsonPath("$.status").value("OPEN"));

        adminMvc.perform(post(ADMIN + "/" + id + "/close")).andExpect(status().isOk());

        asFounder("/" + id).andExpect(jsonPath("$.status").value("CLOSED"));
    }
}
