package com.thub.outpost.grant.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.TestAuth;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

/**
 * OP-027: the details of the wall around /api/v1/admin/**. The full anonymous/founder/admin table for every admin
 * route is in AdminRoutesSecurityIT; this class covers what that table cannot: admins skip onboarding, a founder who
 * has not onboarded is simply forbidden, and @PreAuthorize protects a controller on its own.
 */
class AdminRouteProtectionIT extends AbstractIntegrationTest {

    private static final String BASE = "/api/v1/admin/grants";

    @Autowired
    MockMvc mockMvc;
    @Autowired
    TestAuth auth;

    @Test
    void anAdmin_getsThrough_withoutOnboarding() throws Exception {
        // newAdminBearer() is never onboarded: the gate skips admins.
        mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, auth.newAdminBearer()))
                .andExpect(status().isOk());
    }

    @Test
    void aNotOnboardedFounder_isStillJustForbidden_notAskedToOnboard() throws Exception {
        mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, auth.newNotOnboardedFounderBearer()))
                .andExpect(status().isForbidden());
    }

    @Test
    void methodSecurity_protectsAControllerOutsideTheAdminUrls_onItsOwn() throws Exception {
        // Wall 2 alone: this URL is not under /api/v1/admin/, so only @PreAuthorize stands in the way.
        String url = "/api/v1/test-probe/admin-only";
        mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, auth.newFounderBearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, auth.newAdminBearer()))
                .andExpect(status().isOk());
    }
}
