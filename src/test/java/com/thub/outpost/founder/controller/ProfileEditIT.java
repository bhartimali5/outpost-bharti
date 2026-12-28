package com.thub.outpost.founder.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.lookup.repository.StageRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.FounderBuilder;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** OP-024: PATCH /api/v1/me through the real chain. "Absent" keeps a field, "null" clears only the website. */
class ProfileEditIT extends AbstractIntegrationTest {

    @Autowired
    MockMvc mockMvc;
    @Autowired
    TestDataCleaner cleaner;
    @Autowired
    TestAuth auth;
    @Autowired
    FounderRepository founders;
    @Autowired
    StageRepository stages;
    @Autowired
    SectorRepository sectors;
    @Autowired
    JdbcTemplate jdbc;

    Stage stageA;
    Stage stageB;
    Sector sectorA;
    Founder founder;
    String bearer;

    @BeforeEach
    void setUp() {
        cleaner.clean("founder");
        jdbc.update("UPDATE stage SET active = true");
        jdbc.update("UPDATE sector SET active = true");
        stageA = stages.findByActiveTrueOrderBySortOrderAscNameAsc().get(0);
        stageB = stages.findByActiveTrueOrderBySortOrderAscNameAsc().get(1);
        sectorA = sectors.findByActiveTrueOrderBySortOrderAscNameAsc().get(0);
        founder = founders.save(FounderBuilder.aFounder().verified().onboarded(stageA, sectorA)
                .withWebsite("https://acme.example").build());
        bearer = auth.bearerFor(founder);
    }

    private ResultActions patchMe(String body) throws Exception {
        return mockMvc.perform(patch("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void patchingOneField_changesOnlyThatField() throws Exception {
        patchMe("{\"city\": \"Pune\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.city").value("Pune"))
                .andExpect(jsonPath("$.founderName").value("Asha Rao"))
                .andExpect(jsonPath("$.startupName").value("Acme Labs"))
                .andExpect(jsonPath("$.website").value("https://acme.example"))
                .andExpect(jsonPath("$.stage.id").value(stageA.getId().toString()))
                .andExpect(jsonPath("$.sector.id").value(sectorA.getId().toString()));

        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer)) // really saved
                .andExpect(jsonPath("$.city").value("Pune"))
                .andExpect(jsonPath("$.founderName").value("Asha Rao"));
    }

    @Test
    void severalFieldsAtOnce_andAStageChange_areApplied() throws Exception {
        patchMe("{\"founderName\": \"  Meera K  \", \"startupName\": \"Zed\", \"stageId\": \""
                + stageB.getId() + "\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.founderName").value("Meera K")) // trimmed
                .andExpect(jsonPath("$.startupName").value("Zed"))
                .andExpect(jsonPath("$.stage.id").value(stageB.getId().toString()))
                .andExpect(jsonPath("$.city").value("Hyderabad"));
    }

    @Test
    void websiteNull_clearsIt_butAbsentKeepsIt() throws Exception {
        patchMe("{\"city\": \"Pune\"}").andExpect(jsonPath("$.website").value("https://acme.example"));
        patchMe("{\"website\": null}").andExpect(status().isOk()).andExpect(jsonPath("$.website").value((Object) null));
    }

    @Test
    void aBlankWebsite_clearsIt_andANewOneReplacesIt() throws Exception {
        patchMe("{\"website\": \"\"}").andExpect(jsonPath("$.website").value((Object) null));
        patchMe("{\"website\": \"https://new.example\"}").andExpect(jsonPath("$.website").value("https://new.example"));
    }

    @Test
    void anEmptyObject_changesNothing() throws Exception {
        patchMe("{}").andExpect(status().isOk()).andExpect(jsonPath("$.city").value("Hyderabad"));
    }

    @Test
    void aRequiredFieldCannotBeRemoved_nullOrBlank_is400() throws Exception {
        patchMe("{\"city\": null}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[?(@.field == 'city')]").isNotEmpty());
        patchMe("{\"founderName\": \"  \"}").andExpect(status().isBadRequest());
        patchMe("{\"stageId\": null}").andExpect(status().isBadRequest());
    }

    @Test
    void theEmailAndOtherUnknownFields_areRefused_andNothingIsChanged() throws Exception {
        patchMe("{\"email\": \"new@example.com\", \"city\": \"Pune\", \"role\": \"ADMIN\", \"onboarded\": false}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'email')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'role')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'onboarded')]").isNotEmpty());

        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(jsonPath("$.email").value(founder.getEmail()))
                .andExpect(jsonPath("$.role").value("FOUNDER"))
                .andExpect(jsonPath("$.city").value("Hyderabad")); // the valid city was not applied either
    }

    @Test
    void wrongTypesAndBadValues_are400() throws Exception {
        patchMe("{\"city\": 5}").andExpect(status().isBadRequest());
        patchMe("{\"stageId\": \"not-a-uuid\"}").andExpect(status().isBadRequest());
        patchMe("{\"website\": \"ftp://x.example\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'website')]").isNotEmpty());
        patchMe("{\"city\": \"" + "x".repeat(101) + "\"}").andExpect(status().isBadRequest());
        patchMe("[]").andExpect(status().isBadRequest());
        patchMe("not json").andExpect(status().isBadRequest());
    }

    @Test
    void anUnknownOrDeactivatedStage_is400_listingEachProblem() throws Exception {
        jdbc.update("UPDATE stage SET active = false WHERE id = ?", stageB.getId());

        patchMe("{\"stageId\": \"" + stageB.getId() + "\", \"sectorId\": \"" + UUID.randomUUID() + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'stageId')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'sectorId')]").isNotEmpty());
    }

    @Test
    void aFounderKeepsADeactivatedStage_whenEditingOtherFields() throws Exception {
        jdbc.update("UPDATE stage SET active = false WHERE id = ?", stageA.getId());

        patchMe("{\"city\": \"Pune\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.stage.id").value(stageA.getId().toString()));
    }

    @Test
    void anonymous_is401_andANotOnboardedFounder_isGated403() throws Exception {
        mockMvc.perform(patch("/api/v1/me").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/v1/me").header(HttpHeaders.AUTHORIZATION, auth.newNotOnboardedFounderBearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ONBOARDING_REQUIRED"));
    }
}
