package com.thub.outpost.mentor.controller;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thub.outpost.support.AbstractIntegrationTest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** OP-042 / DoD item 5: every mentor endpoint is documented in OpenAPI with a one-line summary. */
class MentorOpenApiIT extends AbstractIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @ParameterizedTest(name = "{0} {1} is documented under {2}")
    @CsvSource({
            "get,/api/v1/mentors,Mentors",
            "get,/api/v1/mentors/{id},Mentors",
            "post,/api/v1/mentors/apply,Mentors",
            "get,/api/v1/admin/mentors,Admin – Mentors",
            "get,/api/v1/admin/mentors/{id},Admin – Mentors",
            "post,/api/v1/admin/mentors/{id}/approve,Admin – Mentors",
            "post,/api/v1/admin/mentors/{id}/reject,Admin – Mentors",
            "put,/api/v1/admin/mentors/{id},Admin – Mentors",
            "delete,/api/v1/admin/mentors/{id},Admin – Mentors"})
    void everyEndpoint_isDocumented(String method, String path, String tag) throws Exception {
        String op = "$.paths['" + path + "']." + method;
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath(op + ".tags").value(hasItem(tag)))
                .andExpect(jsonPath(op + ".summary", matchesPattern("[^\\n]{1,120}")));
    }
}
