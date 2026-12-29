package com.thub.outpost.partner.controller;

import static com.thub.outpost.support.PartnerBuilder.aPartner;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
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
import com.thub.outpost.partner.repository.PartnerRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.AdminMvc;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.util.LinkedHashMap;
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

/** OP-028: admin partners CRUD, featuring, unique names and the delete rule. Every request is sent as an admin. */
class AdminPartnerControllerIT extends AbstractIntegrationTest {

    private static final String BASE = "/api/v1/admin/partners";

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
    JdbcTemplate jdbc;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        cleaner.clean("partner", "founder");
        mockMvc = AdminMvc.build(context, auth.newAdminBearer());
    }

    private Map<String, Object> body(String name) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("logoUrl", "https://acme.example/logo.png");
        body.put("website", "https://acme.example");
        body.put("sortOrder", 3);
        return body;
    }

    private ResultActions create(Object body) throws Exception {
        return mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions replace(Object id, Object body) throws Exception {
        return mockMvc.perform(put(BASE + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private String createdId(String name) throws Exception {
        JsonNode created = json.readTree(create(body(name)).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString());
        return created.get("id").asText();
    }

    // ---- CRUD happy path -------------------------------------------------------------------------

    @Test
    void create_returns201WithLocation_andANotFeaturedPartner() throws Exception {
        String response = create(body("  Acme Cloud  ")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Acme Cloud")) // trimmed
                .andExpect(jsonPath("$.logoUrl").value("https://acme.example/logo.png"))
                .andExpect(jsonPath("$.website").value("https://acme.example"))
                .andExpect(jsonPath("$.sortOrder").value(3))
                .andExpect(jsonPath("$.featured").value(false))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String id = json.readTree(response).get("id").asText();

        assertThat(partners.count()).isEqualTo(1);
        mockMvc.perform(get(BASE + "/" + id)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
    }

    @Test
    void create_withOnlyAName_usesDefaults_andBlankUrlsCountAsNotGiven() throws Exception {
        create(Map.of("name", "Bare Partner")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.logoUrl").value((Object) null))
                .andExpect(jsonPath("$.sortOrder").value(0));
        Map<String, Object> blank = body("Blank Urls");
        blank.put("logoUrl", "  ");
        blank.put("website", "");
        create(blank).andExpect(status().isCreated()).andExpect(jsonPath("$.website").value((Object) null));
    }

    @Test
    void put_isAFullReplace_aFieldLeftOutIsCleared_andFeaturedIsKept() throws Exception {
        String id = createdId("Acme Cloud");
        mockMvc.perform(post(BASE + "/" + id + "/feature")).andExpect(status().isOk());

        replace(id, Map.of("name", "Acme Cloud Renamed")).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Acme Cloud Renamed"))
                .andExpect(jsonPath("$.logoUrl").value((Object) null))
                .andExpect(jsonPath("$.website").value((Object) null))
                .andExpect(jsonPath("$.sortOrder").value(0))
                .andExpect(jsonPath("$.featured").value(true));
    }

    @Test
    void featureAndUnfeature_toggleTheFlag_andAreSafeToRepeat() throws Exception {
        String id = createdId("Acme Cloud");

        mockMvc.perform(post(BASE + "/" + id + "/feature")).andExpect(jsonPath("$.featured").value(true));
        mockMvc.perform(post(BASE + "/" + id + "/feature")).andExpect(jsonPath("$.featured").value(true));
        mockMvc.perform(post(BASE + "/" + id + "/unfeature")).andExpect(jsonPath("$.featured").value(false));
        mockMvc.perform(post(BASE + "/" + id + "/unfeature")).andExpect(jsonPath("$.featured").value(false));
    }

    @Test
    void delete_removesAPartnerWithoutOffers() throws Exception {
        String id = createdId("Acme Cloud");

        mockMvc.perform(delete(BASE + "/" + id)).andExpect(status().isNoContent());

        assertThat(partners.count()).isZero();
        mockMvc.perform(get(BASE + "/" + id)).andExpect(status().isNotFound());
    }

    // ---- unique names ----------------------------------------------------------------------------

    @Test
    void aDuplicateName_ignoringCase_is409_onCreate() throws Exception {
        createdId("Acme Cloud");

        create(body("acme CLOUD")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PARTNER_NAME_TAKEN"));
        assertThat(partners.count()).isEqualTo(1);
    }

    @Test
    void renamingToAnotherPartnersName_is409_butKeepingYourOwnNameIsFine() throws Exception {
        createdId("Acme Cloud");
        String other = createdId("Beta Tools");

        replace(other, body("Acme Cloud")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PARTNER_NAME_TAKEN"));
        replace(other, body("beta tools")).andExpect(status().isOk()); // only the case changes: still itself
    }

    // ---- validation ------------------------------------------------------------------------------

    @Test
    void validation_errors_are400_withFieldErrors() throws Exception {
        create(Map.of("name", " ")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[?(@.field == 'name')]").isNotEmpty());

        Map<String, Object> bad = body("Bad Urls");
        bad.put("logoUrl", "not a url");
        bad.put("website", "ftp://acme.example");
        create(bad).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'logoUrl')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'website')]").isNotEmpty());

        create(Map.of("name", "x".repeat(256))).andExpect(status().isBadRequest());
        Map<String, Object> negative = body("Negative");
        negative.put("sortOrder", -1);
        create(negative).andExpect(status().isBadRequest());
        create("not an object").andExpect(status().isBadRequest());
        assertThat(partners.count()).isZero();
    }

    @Test
    void anUnknownIdIs404_andANonUuidIs400() throws Exception {
        String missing = UUID.randomUUID().toString();
        mockMvc.perform(get(BASE + "/" + missing)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PARTNER_NOT_FOUND"));
        replace(missing, body("X")).andExpect(status().isNotFound());
        mockMvc.perform(delete(BASE + "/" + missing)).andExpect(status().isNotFound());
        mockMvc.perform(post(BASE + "/" + missing + "/feature")).andExpect(status().isNotFound());
        mockMvc.perform(post(BASE + "/" + missing + "/unfeature")).andExpect(status().isNotFound());
        mockMvc.perform(get(BASE + "/not-a-uuid")).andExpect(status().isBadRequest());
    }

    // ---- list ------------------------------------------------------------------------------------

    @Test
    void list_isPaged_sortedBySortOrderThenName_andFollowsThePagingRules() throws Exception {
        partners.save(aPartner().named("Charlie").withSortOrder(2).build());
        partners.save(aPartner().named("Bravo").withSortOrder(1).build());
        partners.save(aPartner().named("Alpha").withSortOrder(2).build());

        mockMvc.perform(get(BASE)).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", contains("Bravo", "Alpha", "Charlie")))
                .andExpect(jsonPath("$.totalElements").value(3));
        mockMvc.perform(get(BASE).param("sort", "name,desc").param("size", "2").param("page", "0"))
                .andExpect(jsonPath("$.content[*].name", contains("Charlie", "Bravo")))
                .andExpect(jsonPath("$.totalPages").value(2));
        mockMvc.perform(get(BASE).param("size", "51")).andExpect(status().isBadRequest());
        mockMvc.perform(get(BASE).param("sort", "evil")).andExpect(status().isBadRequest());
    }

    // ---- delete refused while offers exist (OP-029 adds the real offer table) ---------------------

    @Test
    void deleting_aPartnerThatARowReferences_is409_andThePartnerIsKept() throws Exception {
        // OP-029's offer table does not exist yet. Any table with a foreign key to partner makes the database refuse
        // the delete in the same way, so a stand-in proves the 409 translation. OP-029 repeats this with real offers.
        jdbc.execute("CREATE TABLE op028_offer_stub (partner_id UUID NOT NULL REFERENCES partner (id))");
        try {
            String id = createdId("Acme Cloud");
            jdbc.update("INSERT INTO op028_offer_stub (partner_id) VALUES (?)", UUID.fromString(id));

            mockMvc.perform(delete(BASE + "/" + id)).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("PARTNER_HAS_OFFERS"));

            assertThat(partners.count()).isEqualTo(1);
        } finally {
            jdbc.execute("DROP TABLE op028_offer_stub");
        }
    }

    // ---- who may call it -------------------------------------------------------------------------

    @Test
    void anonymousIs401_andAFounderIs403() throws Exception {
        mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, "")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, auth.newFounderBearer()))
                .andExpect(status().isForbidden());
    }
}
