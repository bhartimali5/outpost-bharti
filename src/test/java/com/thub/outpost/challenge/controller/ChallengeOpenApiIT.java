package com.thub.outpost.challenge.controller;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thub.outpost.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** OP-035 / DoD item 5: every challenge endpoint is documented in OpenAPI, under its tag, with a one-line summary. */
class ChallengeOpenApiIT extends AbstractIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @ParameterizedTest(name = "{0} {1} is documented under {2}")
    @CsvSource({
            "get,/api/v1/challenges,Challenges",
            "get,/api/v1/challenges/themes,Challenges",
            "get,/api/v1/challenges/{id},Challenges",
            "get,/api/v1/challenges/{id}/apply,Challenges",
            "post,/api/v1/admin/challenges,Admin – Challenges",
            "get,/api/v1/admin/challenges,Admin – Challenges",
            "get,/api/v1/admin/challenges/{id},Admin – Challenges",
            "put,/api/v1/admin/challenges/{id},Admin – Challenges",
            "delete,/api/v1/admin/challenges/{id},Admin – Challenges",
            "post,/api/v1/admin/challenges/{id}/publish,Admin – Challenges",
            "post,/api/v1/admin/challenges/{id}/unpublish,Admin – Challenges",
            "post,/api/v1/admin/challenges/{id}/close,Admin – Challenges"})
    void everyEndpoint_isDocumented_withATag_andAOneLineSummary(String method, String path, String tag) throws Exception {
        String operation = "$.paths['" + path + "']." + method;

        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath(operation + ".tags").value(hasItem(tag)))
                .andExpect(jsonPath(operation + ".summary", matchesPattern("[^\\n]{1,120}"))) // one line
                .andExpect(jsonPath(operation + ".responses").isNotEmpty());
    }

    @Test
    void theChallengeListing_documentsItsFilters_asSeparateQueryParameters() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/challenges'].get.parameters[*].name")
                        .value(hasItem("sectorId")))
                .andExpect(jsonPath("$.paths['/api/v1/challenges'].get.parameters[*].name").value(hasItem("theme")))
                .andExpect(jsonPath("$.paths['/api/v1/challenges'].get.parameters[*].name").value(hasItem("corporate")))
                .andExpect(jsonPath("$.paths['/api/v1/challenges'].get.parameters[*].name").value(hasItem("status")))
                .andExpect(jsonPath("$.paths['/api/v1/challenges'].get.parameters[*].name").value(hasItem("q")))
                .andExpect(jsonPath("$.paths['/api/v1/challenges'].get.parameters[*].name").value(hasItem("sort")))
                .andExpect(jsonPath("$.paths['/api/v1/challenges'].get.parameters[*].name").value(hasItem("page")))
                .andExpect(jsonPath("$.paths['/api/v1/challenges'].get.parameters[*].name").value(hasItem("size")));
    }
}
