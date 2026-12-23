package com.thub.outpost.offer.controller;

import static com.thub.outpost.support.OfferBuilder.anOffer;
import static com.thub.outpost.support.PartnerBuilder.aPartner;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.offer.entity.OfferCategory;
import com.thub.outpost.offer.repository.OfferRepository;
import com.thub.outpost.partner.entity.Partner;
import com.thub.outpost.partner.repository.PartnerRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.AdminMvc;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.context.WebApplicationContext;

/** OP-029: admin offers CRUD, publish/unpublish, filters, and the partner delete rule. Requests are sent as an admin. */
class AdminOfferControllerIT extends AbstractIntegrationTest {

    private static final String BASE = "/api/v1/admin/offers";

    @Autowired
    WebApplicationContext context;
    @Autowired
    ObjectMapper json;
    @Autowired
    TestDataCleaner cleaner;
    @Autowired
    TestAuth auth;
    @Autowired
    PartnerRepository partners;
    @Autowired
    OfferRepository offers;
    @Autowired
    Clock clock;

    MockMvc mockMvc;
    Partner acme;
    Partner beta;
    LocalDate today;

    @BeforeEach
    void setUp() {
        cleaner.clean("offer", "partner", "founder");
        mockMvc = AdminMvc.build(context, auth.newAdminBearer());
        acme = partners.save(aPartner().named("Acme Cloud").build());
        beta = partners.save(aPartner().named("Beta Tools").build());
        today = LocalDate.now(clock);
    }

    private Map<String, Object> body(Partner partner, String headline) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("partnerId", partner.getId().toString());
        body.put("headline", headline);
        body.put("category", "CLOUD");
        body.put("eligibilityNote", "Startups under 2 years old");
        body.put("whatYouGet", "USD 5,000 in credits");
        body.put("howToClaim", "Apply with your T-Hub email");
        body.put("claimUrl", "https://acme.example/claim");
        body.put("claimCode", "THUB2027");
        body.put("validUntil", today.plusMonths(6).toString());
        return body;
    }

    private ResultActions create(Object body) throws Exception {
        return mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions replace(Object id, Object body) throws Exception {
        return mockMvc.perform(put(BASE + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private String createdId(Partner partner, String headline) throws Exception {
        JsonNode created = json.readTree(create(body(partner, headline)).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString());
        return created.get("id").asText();
    }

    // ---- create ----------------------------------------------------------------------------------

    @Test
    void create_returns201WithLocation_asADraftUnderThePartner() throws Exception {
        create(body(acme, "  USD 5,000 AWS credits  ")).andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.containsString("/api/v1/admin/offers/")))
                .andExpect(jsonPath("$.partnerId").value(acme.getId().toString()))
                .andExpect(jsonPath("$.partnerName").value("Acme Cloud"))
                .andExpect(jsonPath("$.headline").value("USD 5,000 AWS credits")) // trimmed
                .andExpect(jsonPath("$.category").value("CLOUD"))
                .andExpect(jsonPath("$.claimCode").value("THUB2027"))
                .andExpect(jsonPath("$.published").value(false))
                .andExpect(jsonPath("$.expired").value(false));

        assertThat(offers.count()).isEqualTo(1);
    }

    @Test
    void create_withOnlyTheRequiredFields_leavesTheOptionalOnesNull() throws Exception {
        create(Map.of("partnerId", acme.getId().toString(), "headline", "Minimal", "category", "SERVICES",
                "whatYouGet", "Hours of advice", "howToClaim", "Email us"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.eligibilityNote").value((Object) null))
                .andExpect(jsonPath("$.claimUrl").value((Object) null))
                .andExpect(jsonPath("$.validUntil").value((Object) null))
                .andExpect(jsonPath("$.expired").value(false)); // no date: never expires
    }

    @Test
    void create_underAnUnknownPartner_is400_withAFieldError() throws Exception {
        Partner ghost = aPartner().build();
        org.springframework.test.util.ReflectionTestUtils.setField(ghost, "id", UUID.randomUUID());

        create(body(ghost, "Orphan")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[?(@.field == 'partnerId')]").isNotEmpty());
        assertThat(offers.count()).isZero();
    }

    @Test
    void create_validation_is400() throws Exception {
        Map<String, Object> noHeadline = body(acme, " ");
        create(noHeadline).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'headline')]").isNotEmpty());

        Map<String, Object> badUrl = body(acme, "Bad url");
        badUrl.put("claimUrl", "not a url");
        create(badUrl).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'claimUrl')]").isNotEmpty());

        Map<String, Object> missing = body(acme, "Missing");
        missing.remove("whatYouGet");
        missing.remove("howToClaim");
        missing.remove("partnerId");
        create(missing).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'whatYouGet')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'howToClaim')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'partnerId')]").isNotEmpty());

        Map<String, Object> badCategory = body(acme, "Bad category");
        badCategory.put("category", "FREE_LUNCH");
        create(badCategory).andExpect(status().isBadRequest());
        Map<String, Object> badDate = body(acme, "Bad date");
        badDate.put("validUntil", "tomorrow");
        create(badDate).andExpect(status().isBadRequest());
        assertThat(offers.count()).isZero();
    }

    // ---- publish / unpublish ---------------------------------------------------------------------

    @Test
    void publishAndUnpublish_toggleTheFlag_andAreSafeToRepeat() throws Exception {
        String id = createdId(acme, "Credits");

        mockMvc.perform(post(BASE + "/" + id + "/publish")).andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(true));
        mockMvc.perform(post(BASE + "/" + id + "/publish")).andExpect(jsonPath("$.published").value(true));
        mockMvc.perform(post(BASE + "/" + id + "/unpublish")).andExpect(jsonPath("$.published").value(false));
        mockMvc.perform(post(BASE + "/" + id + "/unpublish")).andExpect(jsonPath("$.published").value(false));
    }

    // ---- update ----------------------------------------------------------------------------------

    @Test
    void put_isAFullReplace_canMoveTheOfferToAnotherPartner_andKeepsPublished() throws Exception {
        String id = createdId(acme, "Credits");
        mockMvc.perform(post(BASE + "/" + id + "/publish")).andExpect(status().isOk());

        replace(id, Map.of("partnerId", beta.getId().toString(), "headline", "Renamed", "category", "DEV_TOOLS",
                "whatYouGet", "A year of licences", "howToClaim", "Use the link"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.partnerName").value("Beta Tools"))
                .andExpect(jsonPath("$.headline").value("Renamed"))
                .andExpect(jsonPath("$.category").value("DEV_TOOLS"))
                .andExpect(jsonPath("$.claimCode").value((Object) null)) // left out: cleared
                .andExpect(jsonPath("$.validUntil").value((Object) null))
                .andExpect(jsonPath("$.published").value(true));
    }

    @Test
    void put_toAnUnknownPartner_is400_andNothingChanges() throws Exception {
        String id = createdId(acme, "Credits");

        Map<String, Object> bad = body(acme, "Changed");
        bad.put("partnerId", UUID.randomUUID().toString());
        replace(id, bad).andExpect(status().isBadRequest());

        mockMvc.perform(get(BASE + "/" + id)).andExpect(jsonPath("$.headline").value("Credits"));
    }

    // ---- expiry ----------------------------------------------------------------------------------

    @Test
    void expired_isWorkedOutFromValidUntil_andTheLastDayStillCounts() throws Exception {
        String past = createdWithDate("Past", today.minusDays(1));
        String last = createdWithDate("Last day", today);
        String future = createdWithDate("Future", today.plusDays(1));

        mockMvc.perform(get(BASE + "/" + past)).andExpect(jsonPath("$.expired").value(true));
        mockMvc.perform(get(BASE + "/" + last)).andExpect(jsonPath("$.expired").value(false));
        mockMvc.perform(get(BASE + "/" + future)).andExpect(jsonPath("$.expired").value(false));
    }

    private String createdWithDate(String headline, LocalDate validUntil) throws Exception {
        Map<String, Object> body = body(acme, headline);
        body.put("validUntil", validUntil.toString());
        return json.readTree(create(body).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString()).get("id").asText();
    }

    // ---- list and filters ------------------------------------------------------------------------

    @Test
    void list_filtersByPartner_andByPublishedState_andCombinesThem() throws Exception {
        offers.save(anOffer(acme).withHeadline("Acme draft").build());
        offers.save(anOffer(acme).withHeadline("Acme live").published().build());
        offers.save(anOffer(beta).withHeadline("Beta live").published().build());

        mockMvc.perform(get(BASE)).andExpect(jsonPath("$.totalElements").value(3));
        mockMvc.perform(get(BASE).param("partnerId", acme.getId().toString()))
                .andExpect(jsonPath("$.content[*].headline", containsInAnyOrder("Acme draft", "Acme live")));
        mockMvc.perform(get(BASE).param("published", "true"))
                .andExpect(jsonPath("$.content[*].headline", containsInAnyOrder("Acme live", "Beta live")));
        mockMvc.perform(get(BASE).param("published", "false"))
                .andExpect(jsonPath("$.content[*].headline", contains("Acme draft")));
        mockMvc.perform(get(BASE).param("partnerId", beta.getId().toString()).param("published", "false"))
                .andExpect(jsonPath("$.totalElements").value(0)).andExpect(jsonPath("$.content").isEmpty());
        mockMvc.perform(get(BASE).param("partnerId", UUID.randomUUID().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void list_followsThePagingRules_andRejectsBadFilterValues() throws Exception {
        offers.save(anOffer(acme).withHeadline("B").build());
        offers.save(anOffer(acme).withHeadline("A").build());

        mockMvc.perform(get(BASE).param("sort", "headline,asc"))
                .andExpect(jsonPath("$.content[*].headline", contains("A", "B")));
        mockMvc.perform(get(BASE).param("size", "1").param("page", "1"))
                .andExpect(jsonPath("$.content.length()").value(1)).andExpect(jsonPath("$.totalPages").value(2));
        mockMvc.perform(get(BASE).param("size", "51")).andExpect(status().isBadRequest());
        mockMvc.perform(get(BASE).param("sort", "evil")).andExpect(status().isBadRequest());
        mockMvc.perform(get(BASE).param("partnerId", "not-a-uuid")).andExpect(status().isBadRequest());
        mockMvc.perform(get(BASE).param("published", "maybe")).andExpect(status().isBadRequest());
    }

    // ---- get, delete -----------------------------------------------------------------------------

    @Test
    void anUnknownIdIs404_andANonUuidIs400() throws Exception {
        String missing = UUID.randomUUID().toString();
        mockMvc.perform(get(BASE + "/" + missing)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("OFFER_NOT_FOUND"));
        replace(missing, body(acme, "X")).andExpect(status().isNotFound());
        mockMvc.perform(delete(BASE + "/" + missing)).andExpect(status().isNotFound());
        mockMvc.perform(post(BASE + "/" + missing + "/publish")).andExpect(status().isNotFound());
        mockMvc.perform(post(BASE + "/" + missing + "/unpublish")).andExpect(status().isNotFound());
        mockMvc.perform(get(BASE + "/not-a-uuid")).andExpect(status().isBadRequest());
    }

    @Test
    void delete_removesTheOffer_butNotItsPartner() throws Exception {
        String id = createdId(acme, "Credits");

        mockMvc.perform(delete(BASE + "/" + id)).andExpect(status().isNoContent());

        assertThat(offers.count()).isZero();
        assertThat(partners.existsById(acme.getId())).isTrue();
    }

    // ---- the link with partners (OP-028's rule, now with real offers) ----------------------------

    @Test
    void aPartnerWithOffers_cannotBeDeleted_untilItsOffersAreGone() throws Exception {
        String offerId = createdId(acme, "Credits");
        String partnerUrl = "/api/v1/admin/partners/" + acme.getId();

        mockMvc.perform(delete(partnerUrl)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PARTNER_HAS_OFFERS"));
        assertThat(partners.existsById(acme.getId())).isTrue();

        mockMvc.perform(delete(BASE + "/" + offerId)).andExpect(status().isNoContent());
        mockMvc.perform(delete(partnerUrl)).andExpect(status().isNoContent());
        assertThat(partners.existsById(acme.getId())).isFalse();
    }

    @Test
    void movingTheLastOfferAway_letsThePartnerBeDeleted() throws Exception {
        String offerId = createdId(acme, "Credits");
        replace(offerId, body(beta, "Credits")).andExpect(status().isOk());

        mockMvc.perform(delete("/api/v1/admin/partners/" + acme.getId())).andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/v1/admin/partners/" + beta.getId())).andExpect(status().isConflict());
    }

    // ---- who may call it -------------------------------------------------------------------------

    @Test
    void anonymousIs401_andAFounderIs403() throws Exception {
        mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, "")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, auth.newFounderBearer()))
                .andExpect(status().isForbidden());
        assertThat(OfferCategory.values()).hasSize(4);
    }
}
