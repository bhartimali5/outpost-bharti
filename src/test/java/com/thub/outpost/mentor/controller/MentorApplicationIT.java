package com.thub.outpost.mentor.controller;

import static com.thub.outpost.support.MentorBuilder.aMentor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.mentor.entity.MentorStatus;
import com.thub.outpost.mentor.repository.ExpertiseTagRepository;
import com.thub.outpost.mentor.repository.MentorRepository;
import com.thub.outpost.mentor.service.ApplicationRateLimiter;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** OP-040: the public mentor application form through the real security chain and a real Postgres. */
class MentorApplicationIT extends AbstractIntegrationTest {

    private static final String APPLY = "/api/v1/mentors/apply";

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
    ApplicationRateLimiter limiter;
    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    @AfterEach
    void tidy() {
        cleaner.clean("mentor", "expertise_tag", "founder");
        limiter.clear(); // the limiter's counts live in the shared application context
    }

    private Map<String, Object> form(String email) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", "Asha Rao");
        body.put("email", email);
        body.put("headline", "CTO at Acme");
        body.put("bio", "Built three startups and sold one.");
        body.put("expertise", List.of("Pricing", "Fundraising"));
        body.put("calcomUrl", "https://cal.com/asha");
        return body;
    }

    private ResultActions apply(Object body) throws Exception {
        return apply(body, "127.0.0.1");
    }

    private ResultActions apply(Object body, String address) throws Exception {
        MockHttpServletRequestBuilder request = post(APPLY).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)).with(r -> {
                    r.setRemoteAddr(address);
                    return r;
                });
        return mockMvc.perform(request);
    }

    // ---- the happy path --------------------------------------------------------------------------

    @Test
    void anApplication_is202_createsAPendingUnpublishedMentor_andStoresTheEmailPrivately() throws Exception {
        Map<String, Object> body = form("Asha@Example.COM");
        body.put("photoUrl", "https://cdn.example/asha.png");
        body.put("linkedinUrl", "https://www.linkedin.com/in/asha");

        apply(body).andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.email").doesNotExist()).andExpect(jsonPath("$.id").doesNotExist());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM mentor", String.class)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT published FROM mentor", Boolean.class)).isFalse();
        assertThat(jdbc.queryForObject("SELECT name FROM mentor", String.class)).isEqualTo("Asha Rao");
        assertThat(jdbc.queryForObject("SELECT photo_url FROM mentor", String.class)).isEqualTo("https://cdn.example/asha.png");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor_link WHERE label = 'LinkedIn'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT email FROM mentor_application", String.class)).isEqualTo("asha@example.com");
        assertThat(jdbc.queryForObject("SELECT decided_at FROM mentor_application", java.sql.Timestamp.class)).isNull();
        assertThat(jdbc.queryForObject("SELECT submitted_at FROM mentor_application", java.sql.Timestamp.class)).isNotNull();
        assertThat(jdbc.queryForList("SELECT t.name FROM mentor_expertise me JOIN expertise_tag t ON t.id = me.tag_id",
                String.class)).containsExactlyInAnyOrder("Pricing", "Fundraising");
    }

    @Test
    void thePendingApplicant_isInvisibleToFounders_inTheListingAndTheDetail() throws Exception {
        apply(form("asha@example.com")).andExpect(status().isAccepted());
        String founder = auth.newFounderBearer();
        String id = jdbc.queryForObject("SELECT id::text FROM mentor", String.class);

        mockMvc.perform(get("/api/v1/mentors").header(HttpHeaders.AUTHORIZATION, founder))
                .andExpect(jsonPath("$.totalElements").value(0)).andExpect(jsonPath("$.content", hasSize(0)));
        mockMvc.perform(get("/api/v1/mentors/" + id).header(HttpHeaders.AUTHORIZATION, founder))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/mentors").param("q", "asha").header(HttpHeaders.AUTHORIZATION, founder))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void theApplicantsEmail_neverAppearsInAnyPublicResponse_evenAfterApproval() throws Exception {
        apply(form("secret.applicant@example.com")).andExpect(status().isAccepted());
        jdbc.update("UPDATE mentor SET status = 'APPROVED', published = true");
        String founder = auth.newFounderBearer();
        String id = jdbc.queryForObject("SELECT id::text FROM mentor", String.class);

        String list = mockMvc.perform(get("/api/v1/mentors").header(HttpHeaders.AUTHORIZATION, founder))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String detail = mockMvc.perform(get("/api/v1/mentors/" + id).header(HttpHeaders.AUTHORIZATION, founder))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(list + detail).doesNotContain("secret.applicant").doesNotContain("@example.com");
    }

    @Test
    void topics_areMatchedIgnoringCase_andNeverDuplicated() throws Exception {
        tags.save(new com.thub.outpost.mentor.entity.ExpertiseTag("Pricing"));
        Map<String, Object> body = form("a@example.com");
        body.put("expertise", List.of("pricing", "  New   Topic ", "NEW topic"));

        apply(body).andExpect(status().isAccepted());

        assertThat(jdbc.queryForList("SELECT name FROM expertise_tag ORDER BY name", String.class))
                .containsExactly("New Topic", "Pricing"); // the existing "Pricing" was reused, "NEW topic" was a repeat
        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor_expertise", Integer.class)).isEqualTo(2);
    }

    @Test
    void aSecondApplicantWithTheSameTopic_sharesTheTag() throws Exception {
        apply(form("one@example.com")).andExpect(status().isAccepted());
        apply(form("two@example.com")).andExpect(status().isAccepted());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM expertise_tag", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor_expertise", Integer.class)).isEqualTo(4);
    }

    // ---- who may apply ---------------------------------------------------------------------------

    @Test
    void noSignInIsNeeded_andASignedInFounderWhoHasNotOnboardedMayApplyToo() throws Exception {
        apply(form("anon@example.com")).andExpect(status().isAccepted());

        mockMvc.perform(post(APPLY).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, auth.newNotOnboardedFounderBearer())
                        .content(json.writeValueAsString(form("signedin@example.com"))))
                .andExpect(status().isAccepted());
        mockMvc.perform(post(APPLY).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not-a-valid-token")
                        .content(json.writeValueAsString(form("badtoken@example.com"))))
                .andExpect(status().isAccepted()); // a stale token must not break a public form
    }

    // ---- duplicates ------------------------------------------------------------------------------

    @Test
    void aSecondOpenApplicationForTheSameEmail_is409_evenWithAnotherCase() throws Exception {
        apply(form("asha@example.com")).andExpect(status().isAccepted());

        apply(form("ASHA@Example.com")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPLICATION_ALREADY_PENDING"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor_application", Integer.class)).isEqualTo(1);
    }

    @Test
    void afterADecision_thePersonMayApplyAgain() throws Exception {
        apply(form("asha@example.com")).andExpect(status().isAccepted());
        jdbc.update("UPDATE mentor_application SET decided_at = now()");

        apply(form("asha@example.com")).andExpect(status().isAccepted());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor_application", Integer.class)).isEqualTo(2);
    }

    @Test
    void twoSimultaneousApplicationsWithTheSameEmail_oneWins_andTheOtherIs409() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                String address = "10.0.0." + (i + 1);
                results.add(pool.submit(() -> {
                    start.await();
                    return apply(form("race@example.com"), address).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();

            List<Integer> statuses = List.of(results.get(0).get(30, TimeUnit.SECONDS), results.get(1).get(30, TimeUnit.SECONDS));

            assertThat(statuses).containsExactlyInAnyOrder(202, 409);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor_application", Integer.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor", Integer.class)).isEqualTo(1); // no orphan mentor
        } finally {
            pool.shutdownNow();
        }
    }

    // ---- validation ------------------------------------------------------------------------------

    @ParameterizedTest(name = "calcomUrl {0} is refused")
    @ValueSource(strings = {"https://example.com/asha", "http://cal.com/asha", "https://cal.com", "https://cal.com/",
            "https://cal.com.evil.example/asha", "https://evil.example/cal.com/asha", "https://cal.com@evil.example/asha",
            "https://notcal.com/asha", "https://user:pw@cal.com/asha", "ftp://cal.com/asha", "cal.com/asha",
            "https://cal.com/a sha"})
    void calcomUrlMustBeACalComAddress(String url) throws Exception {
        Map<String, Object> body = form("a@example.com");
        body.put("calcomUrl", url);

        apply(body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[?(@.field == 'calcomUrl')]").isNotEmpty());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor", Integer.class)).isZero();
    }

    @ParameterizedTest(name = "calcomUrl {0} is accepted")
    @ValueSource(strings = {"https://cal.com/asha", "https://cal.com/asha/30min", "https://app.cal.com/asha",
            "https://CAL.COM/Asha", "https://team.cal.com/asha/intro"})
    void calcomAddressesAreAccepted(String url) throws Exception {
        Map<String, Object> body = form(url.hashCode() + "@example.com");
        body.put("calcomUrl", url);

        apply(body, "10.1.1." + Math.abs(url.hashCode() % 200)).andExpect(status().isAccepted());
    }

    @Test
    void expertise_needsOneToFiveTopics() throws Exception {
        Map<String, Object> none = form("a@example.com");
        none.put("expertise", List.of());
        apply(none).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[?(@.field == 'expertise')]").isNotEmpty());

        Map<String, Object> six = form("a@example.com");
        six.put("expertise", List.of("A", "B", "C", "D", "E", "F"));
        apply(six).andExpect(status().isBadRequest());

        Map<String, Object> missing = form("a@example.com");
        missing.remove("expertise");
        apply(missing).andExpect(status().isBadRequest());

        Map<String, Object> blankTopic = form("a@example.com");
        blankTopic.put("expertise", List.of("Pricing", "  "));
        apply(blankTopic).andExpect(status().isBadRequest());

        Map<String, Object> longTopic = form("a@example.com");
        longTopic.put("expertise", List.of("x".repeat(101)));
        apply(longTopic).andExpect(status().isBadRequest());

        Map<String, Object> five = form("five@example.com");
        five.put("expertise", List.of("A", "B", "C", "D", "E"));
        apply(five).andExpect(status().isAccepted());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor", Integer.class)).isEqualTo(1);
    }

    @Test
    void everyRequiredField_isRequired_andReportedTogether() throws Exception {
        apply(Map.of()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.length()").value(6))
                .andExpect(jsonPath("$.errors[?(@.field == 'name')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'email')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'headline')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'bio')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'expertise')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'calcomUrl')]").isNotEmpty());
    }

    @Test
    void badEmailsAndOptionalUrls_are400() throws Exception {
        for (String email : List.of("not-an-email", "a@", "@b.com", "a b@c.com")) {
            apply(form(email)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[?(@.field == 'email')]").isNotEmpty());
        }
        Map<String, Object> badPhoto = form("a@example.com");
        badPhoto.put("photoUrl", "not a url");
        apply(badPhoto).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[?(@.field == 'photoUrl')]").isNotEmpty());

        Map<String, Object> notLinkedin = form("a@example.com");
        notLinkedin.put("linkedinUrl", "https://evil.example/in/asha");
        apply(notLinkedin).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'linkedinUrl')]").isNotEmpty());

        Map<String, Object> blankOptional = form("blank@example.com");
        blankOptional.put("photoUrl", "  ");
        blankOptional.put("linkedinUrl", "");
        apply(blankOptional).andExpect(status().isAccepted());
        apply("not json").andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor", Integer.class)).isEqualTo(1);
    }

    // ---- rate limit ------------------------------------------------------------------------------

    @Test
    void theSixthApplicationFromOneAddressInAnHour_is429_withARetryAfter() throws Exception {
        for (int i = 1; i <= 5; i++) {
            apply(form("person" + i + "@example.com"), "203.0.113.7").andExpect(status().isAccepted());
        }

        apply(form("person6@example.com"), "203.0.113.7").andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor", Integer.class)).isEqualTo(5);
        apply(form("other@example.com"), "203.0.113.8").andExpect(status().isAccepted()); // another address is fine
    }

    @Test
    void aSubmissionThatFailsValidation_doesNotUseUpTheAllowance() throws Exception {
        for (int i = 0; i < 10; i++) {
            apply(Map.of(), "203.0.113.9").andExpect(status().isBadRequest());
        }

        for (int i = 1; i <= 5; i++) {
            apply(form("ok" + i + "@example.com"), "203.0.113.9").andExpect(status().isAccepted());
        }
    }

    // ---- documentation ---------------------------------------------------------------------------

    @Test
    void theEndpoint_isDocumented_asPublic() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/mentors/apply'].post.tags", contains("Mentors")))
                .andExpect(jsonPath("$.paths['/api/v1/mentors/apply'].post.security").isEmpty())
                .andExpect(jsonPath("$.paths['/api/v1/mentors/apply'].post.responses['429']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/mentors/apply'].post.responses['202']").exists());
        assertThat(aMentor().build().getStatus()).isEqualTo(MentorStatus.PENDING);
    }
}
