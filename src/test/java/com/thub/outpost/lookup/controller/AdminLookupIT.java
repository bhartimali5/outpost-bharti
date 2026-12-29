package com.thub.outpost.lookup.controller;

import static com.thub.outpost.support.GrantBuilder.aGrant;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.grant.repository.GrantRepository;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.lookup.repository.StageRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.FounderBuilder;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * OP-025 admin half. The lookup tables hold seed data shared by every test, so these tests only ever create rows
 * named "OP025 ..." and delete them afterwards, and restore the one seed row they deactivate.
 */
class AdminLookupIT extends AbstractIntegrationTest {

    private static final String PREFIX = "OP025 ";

    @Autowired
    WebApplicationContext context;
    /** Built in tidy(): every request carries an ADMIN token unless the test sets its own Authorization header. */
    MockMvc mockMvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    TestDataCleaner cleaner;
    @Autowired
    TestAuth auth;
    @Autowired
    FounderRepository founders;
    @Autowired
    GrantRepository grants;
    @Autowired
    StageRepository stages;
    @Autowired
    SectorRepository sectors;

    @BeforeEach
    @AfterEach
    void tidy() {
        cleaner.clean("founder", "grant");
        jdbc.update("DELETE FROM stage WHERE name LIKE ?", PREFIX + "%");
        jdbc.update("DELETE FROM sector WHERE name LIKE ?", PREFIX + "%");
        jdbc.update("UPDATE stage SET active = true");
        jdbc.update("UPDATE sector SET active = true");
        // After the clean-up above, which deletes founders: the admin must be created last.
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .defaultRequest(get("/").header(HttpHeaders.AUTHORIZATION, auth.newAdminBearer()))
                .build();
    }

    private ResultActions create(String kind, Object body) throws Exception {
        return mockMvc.perform(post("/api/v1/admin/lookups/" + kind).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private ResultActions update(String kind, Object id, Object body) throws Exception {
        return mockMvc.perform(put("/api/v1/admin/lookups/" + kind + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private String createId(String kind, String name) throws Exception {
        JsonNode created = json.readTree(create(kind, Map.of("name", PREFIX + name)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        return created.get("id").asText();
    }

    private ResultActions publicList(String kind) throws Exception {
        return mockMvc.perform(get("/api/v1/lookups/" + kind));
    }

    // ---- create ----------------------------------------------------------------------------------

    @Test
    void create_returns201WithLocation_andGoesLastByDefault() throws Exception {
        int max = jdbc.queryForObject("SELECT max(sort_order) FROM stage", Integer.class);

        create("stages", Map.of("name", "  " + PREFIX + "Pre-seed  ")).andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("/api/v1/admin/lookups/stages/")))
                .andExpect(jsonPath("$.name").value(PREFIX + "Pre-seed")) // trimmed
                .andExpect(jsonPath("$.sortOrder").value(max + 1))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void create_acceptsAnExplicitSortOrder_forSectorsToo() throws Exception {
        create("sectors", Map.of("name", PREFIX + "SpaceTech", "sortOrder", 0)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.sortOrder").value(0));
    }

    @Test
    void create_withADuplicateName_ignoringCase_is409() throws Exception {
        create("stages", Map.of("name", "idea")).andExpect(status().isConflict()) // "Idea" is a seed value
                .andExpect(jsonPath("$.code").value("LOOKUP_NAME_TAKEN"));
        createId("sectors", "Robotics");
        create("sectors", Map.of("name", PREFIX.toLowerCase() + "ROBOTICS")).andExpect(status().isConflict());
    }

    @Test
    void create_validation_is400() throws Exception {
        create("stages", Map.of("name", " ")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'name')]").isNotEmpty());
        create("stages", Map.of("name", "x".repeat(101))).andExpect(status().isBadRequest());
        create("stages", Map.of("name", PREFIX + "Neg", "sortOrder", -1)).andExpect(status().isBadRequest());
    }

    // ---- update, deactivate ----------------------------------------------------------------------

    @Test
    void update_renamesReordersAndKeepsTheId() throws Exception {
        String id = createId("stages", "Pre-seed");

        update("stages", id, Map.of("name", PREFIX + "Pre-seed 2", "sortOrder", 42, "active", true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.name").value(PREFIX + "Pre-seed 2"))
                .andExpect(jsonPath("$.sortOrder").value(42));
    }

    @Test
    void renamingToItsOwnName_isFine_butToAnotherValuesName_is409() throws Exception {
        String id = createId("sectors", "Mobility");

        update("sectors", id, Map.of("name", PREFIX + "Mobility", "sortOrder", 1, "active", true))
                .andExpect(status().isOk());
        update("sectors", id, Map.of("name", "FinTech", "sortOrder", 1, "active", true))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LOOKUP_NAME_TAKEN"));
    }

    @Test
    void update_needsEveryField_andAnExistingId() throws Exception {
        String id = createId("stages", "Pre-seed");
        update("stages", id, Map.of("name", PREFIX + "x")).andExpect(status().isBadRequest());
        update("stages", UUID.randomUUID(), Map.of("name", "a", "sortOrder", 1, "active", true))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("STAGE_NOT_FOUND"));
        update("sectors", UUID.randomUUID(), Map.of("name", "a", "sortOrder", 1, "active", true))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SECTOR_NOT_FOUND"));
    }

    @Test
    void aDeactivatedStage_leavesThePublicList_butStaysInTheAdminList_andFoundersKeepIt() throws Exception {
        Stage seed = stages.findByActiveTrueOrderBySortOrderAscNameAsc().get(0);
        Sector sector = sectors.findByActiveTrueOrderBySortOrderAscNameAsc().get(0);
        Founder founder = founders.save(FounderBuilder.aFounder().verified().onboarded(seed, sector).build());

        update("stages", seed.getId(), Map.of("name", seed.getName(), "sortOrder", seed.getSortOrder(),
                "active", false)).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));

        publicList("stages").andExpect(status().isOk()).andExpect(jsonPath("$[*].id", not(hasItem(seed.getId().toString()))));
        mockMvc.perform(get("/api/v1/admin/lookups/stages")).andExpect(jsonPath("$[*].id", hasItem(seed.getId().toString())));
        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, auth.bearerFor(founder)))
                .andExpect(jsonPath("$.stage.id").value(seed.getId().toString())); // the founder keeps it
    }

    @Test
    void reactivating_putsItBackInThePublicList() throws Exception {
        String id = createId("sectors", "Mobility");
        update("sectors", id, Map.of("name", PREFIX + "Mobility", "sortOrder", 99, "active", false));
        publicList("sectors").andExpect(jsonPath("$[*].id", not(hasItem(id))));

        update("sectors", id, Map.of("name", PREFIX + "Mobility", "sortOrder", 99, "active", true));
        publicList("sectors").andExpect(jsonPath("$[*].id", hasItem(id)));
    }

    // ---- delete ----------------------------------------------------------------------------------

    @Test
    void deleting_anUnusedValue_is204_andItIsGone() throws Exception {
        String id = createId("stages", "Pre-seed");

        mockMvc.perform(delete("/api/v1/admin/lookups/stages/" + id)).andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/admin/lookups/stages")).andExpect(jsonPath("$[*].id", not(hasItem(id))));
        mockMvc.perform(delete("/api/v1/admin/lookups/stages/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void deleting_aValueAFounderUses_is409_evenWhenDeactivated() throws Exception {
        Stage stage = stages.save(new Stage(PREFIX + "Used by founder", 90));
        Sector sector = sectors.findByActiveTrueOrderBySortOrderAscNameAsc().get(0);
        founders.save(FounderBuilder.aFounder().verified().onboarded(stage, sector).build());

        mockMvc.perform(delete("/api/v1/admin/lookups/stages/" + stage.getId())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOOKUP_IN_USE"));

        update("stages", stage.getId(), Map.of("name", stage.getName(), "sortOrder", 90, "active", false));
        mockMvc.perform(delete("/api/v1/admin/lookups/stages/" + stage.getId())).andExpect(status().isConflict());
    }

    @Test
    void deleting_aValueAGrantUses_is409() throws Exception {
        Sector sector = sectors.save(new Sector(PREFIX + "Used by grant", 90));
        grants.save(aGrant().published().withSectors(sector).build());

        mockMvc.perform(delete("/api/v1/admin/lookups/sectors/" + sector.getId())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOOKUP_IN_USE"));
    }

    // ---- url -------------------------------------------------------------------------------------

    @Test
    void anUnknownList_is404() throws Exception {
        mockMvc.perform(get("/api/v1/admin/lookups/stagess")).andExpect(status().isNotFound());
        create("colours", Map.of("name", "x")).andExpect(status().isNotFound());
    }
}
