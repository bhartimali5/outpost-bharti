package com.thub.outpost.lookup.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** The stage and sector dropdown endpoints (OP-025, public half) against a real Postgres. */
class LookupIT extends AbstractIntegrationTest {

    @Autowired
    MockMvc mockMvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    TestDataCleaner cleaner;
    @Autowired
    TestAuth auth;

    @BeforeEach
    void cleanFounders() {
        cleaner.clean("founder");
    }

    // ---- the lists -------------------------------------------------------------------------------

    @Test
    void stages_arePublic_andListedInTheOrderTHubSet() throws Exception {
        List<String> expected = jdbc.queryForList(
                "SELECT id::text FROM stage WHERE active ORDER BY sort_order, name", String.class);

        JsonNode stages = body("/api/v1/lookups/stages");

        assertThat(ids(stages)).containsExactlyElementsOf(expected).isNotEmpty();
        assertThat(stages.get(0).get("name").asText()).isNotBlank();
    }

    @Test
    void sectors_arePublic_andListedInTheOrderTHubSet() throws Exception {
        List<String> expected = jdbc.queryForList(
                "SELECT id::text FROM sector WHERE active ORDER BY sort_order, name", String.class);

        assertThat(ids(body("/api/v1/lookups/sectors"))).containsExactlyElementsOf(expected).isNotEmpty();
    }

    @Test
    void eachItem_hasOnlyAnIdAndAName() throws Exception {
        mockMvc.perform(get("/api/v1/lookups/stages"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$[0].id").isNotEmpty())
                .andExpect(jsonPath("$[0].name").isNotEmpty())
                .andExpect(jsonPath("$[0].active").doesNotExist())
                .andExpect(jsonPath("$[0].sortOrder").doesNotExist());
    }

    @Test
    void aDeactivatedStage_isNoLongerOffered() throws Exception {
        String first = jdbc.queryForObject("SELECT id::text FROM stage ORDER BY sort_order, name LIMIT 1", String.class);
        jdbc.update("UPDATE stage SET active = false WHERE id = ?::uuid", first);
        try {
            assertThat(ids(body("/api/v1/lookups/stages"))).doesNotContain(first);
        } finally {
            jdbc.update("UPDATE stage SET active = true WHERE id = ?::uuid", first);
        }
    }

    @Test
    void valuesWithTheSameSortOrder_areOrderedByName() throws Exception {
        jdbc.update("INSERT INTO sector (name, sort_order) VALUES ('zz-test B', -10), ('zz-test A', -10), ('zz-test C', -20)");
        try {
            List<String> names = names(body("/api/v1/lookups/sectors"));

            assertThat(names.subList(0, 3)).containsExactly("zz-test C", "zz-test A", "zz-test B");
        } finally {
            jdbc.update("DELETE FROM sector WHERE name LIKE 'zz-test %'");
        }
    }

    // ---- who may call them -----------------------------------------------------------------------

    @Test
    void aStaleOrGarbageToken_doesNotBreakTheLists() throws Exception {
        mockMvc.perform(get("/api/v1/lookups/stages").header(HttpHeaders.AUTHORIZATION, "Bearer not.a.token"))
                .andExpect(status().isOk());
    }

    @Test
    void aFounderWhoHasNotOnboarded_canReadThem_whichTheOnboardingFormNeeds() throws Exception {
        String bearer = auth.newNotOnboardedFounderBearer();

        mockMvc.perform(get("/api/v1/lookups/stages").header(HttpHeaders.AUTHORIZATION, bearer)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/lookups/sectors").header(HttpHeaders.AUTHORIZATION, bearer)).andExpect(status().isOk());
        // ...while the rest of the API stays closed to them.
        mockMvc.perform(get("/api/v1/grants").header(HttpHeaders.AUTHORIZATION, bearer)).andExpect(status().isForbidden());
    }

    @Test
    void onlyGetIsPublic_writingWithoutATokenIs401() throws Exception {
        mockMvc.perform(post("/api/v1/lookups/stages").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hacked\"}"))
                .andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM stage WHERE name = 'Hacked'", Integer.class)).isZero();
    }

    // ---- the point of it all ---------------------------------------------------------------------

    @Test
    void aFounder_canOnboardWithIdsTakenFromTheLookups() throws Exception {
        String bearer = auth.newNotOnboardedFounderBearer();
        String stageId = body("/api/v1/lookups/stages").get(0).get("id").asText();
        String sectorId = body("/api/v1/lookups/sectors").get(0).get("id").asText();

        mockMvc.perform(post("/api/v1/me/onboarding").header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("founderName", "Asha Rao", "startupName", "Acme Labs",
                                "stageId", stageId, "sectorId", sectorId, "city", "Hyderabad"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboarded").value(true))
                .andExpect(jsonPath("$.stage.id").value(stageId))
                .andExpect(jsonPath("$.sector.id").value(sectorId));
    }

    // ---- documentation ---------------------------------------------------------------------------

    @Test
    void theEndpointsAreDocumented_underTheirOwnTag_withoutALock() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/lookups/stages'].get.tags[0]").value("Lookups"))
                .andExpect(jsonPath("$.paths['/api/v1/lookups/sectors'].get.tags[0]").value("Lookups"))
                .andExpect(jsonPath("$.paths['/api/v1/lookups/stages'].get.security.length()").value(0))
                .andExpect(jsonPath("$.paths['/api/v1/lookups/sectors'].get.security.length()").value(0));
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private JsonNode body(String url) throws Exception {
        return json.readTree(mockMvc.perform(get(url)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private static List<String> ids(JsonNode items) {
        List<String> ids = new ArrayList<>();
        items.forEach(item -> ids.add(item.get("id").asText()));
        return ids;
    }

    private static List<String> names(JsonNode items) {
        List<String> names = new ArrayList<>();
        items.forEach(item -> names.add(item.get("name").asText()));
        return names;
    }
}
