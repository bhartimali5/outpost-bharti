package com.thub.outpost.grant.controller;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.TestAuth;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * OP-026's admin rows ("each admin endpoint 403 founder, 200 admin"), and the reason they cannot run yet.
 *
 * Admin routes are open until OP-027 (the OP-010 story says so, and OP-027 is not built). So this class has two parts:
 * <ul>
 *   <li>{@link #adminRoutes_areOpenUntilOp027} is ACTIVE. It is the tripwire: it passes today and fails the day
 *       OP-027 protects the routes, which is the signal to delete it and enable the next test.</li>
 *   <li>{@link #adminRoutes_needAnAdmin} is the real expectation, DISABLED. Enable it with OP-027. It was run once
 *       against a temporary copy of the OP-027 rule to prove it passes then.</li>
 * </ul>
 */
class AdminRoutesSecurityIT extends AbstractIntegrationTest {

    @Autowired
    MockMvc mockMvc;
    @Autowired
    TestAuth auth;

    /** method, url, status for an admin when the route is reachable (the random id makes most of them 404). */
    static Stream<Arguments> adminRoutes() {
        String id = UUID.randomUUID().toString();
        return Stream.of(
                Arguments.of("GET", "/api/v1/admin/grants", 200),
                Arguments.of("POST", "/api/v1/admin/grants", 400),
                Arguments.of("GET", "/api/v1/admin/grants/" + id, 404),
                Arguments.of("PUT", "/api/v1/admin/grants/" + id, 400),
                Arguments.of("DELETE", "/api/v1/admin/grants/" + id, 404),
                Arguments.of("POST", "/api/v1/admin/grants/" + id + "/publish", 404),
                Arguments.of("POST", "/api/v1/admin/grants/" + id + "/unpublish", 404),
                Arguments.of("POST", "/api/v1/admin/grants/" + id + "/expire", 404),
                Arguments.of("GET", "/api/v1/admin/lookups/stages", 200),
                Arguments.of("POST", "/api/v1/admin/lookups/stages", 400),
                Arguments.of("PUT", "/api/v1/admin/lookups/stages/" + id, 400),
                Arguments.of("DELETE", "/api/v1/admin/lookups/stages/" + id, 404),
                Arguments.of("GET", "/api/v1/admin/lookups/sectors", 200));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request(String method, String url,
            String authorization) {
        var request = MockMvcRequestBuilders.request(HttpMethod.valueOf(method), url)
                .contentType(MediaType.APPLICATION_JSON).content("{}");
        return authorization == null ? request : request.header(HttpHeaders.AUTHORIZATION, authorization);
    }

    @ParameterizedTest(name = "{0} {1}: open to an anonymous caller until OP-027")
    @MethodSource("adminRoutes")
    void adminRoutes_areOpenUntilOp027(String method, String url, int reachable) throws Exception {
        mockMvc.perform(request(method, url, null)).andExpect(status().is(reachable));
    }

    @Disabled("Enable with OP-027, when /api/v1/admin/** starts requiring the ADMIN role")
    @ParameterizedTest(name = "{0} {1}: 401 anonymous, 403 founder, {2} admin")
    @MethodSource("adminRoutes")
    void adminRoutes_needAnAdmin(String method, String url, int reachable) throws Exception {
        mockMvc.perform(request(method, url, null)).andExpect(status().isUnauthorized());
        mockMvc.perform(request(method, url, auth.newFounderBearer())).andExpect(status().isForbidden());
        mockMvc.perform(request(method, url, auth.newAdminBearer())).andExpect(status().is(reachable));
    }

    @Test
    void otherRoutes_stillRequireAuthentication() throws Exception {
        // Guards the guard: leaving the admin path open must not have opened anything else.
        mockMvc.perform(request("GET", "/api/v1/grants", null)).andExpect(status().isUnauthorized());
    }
}
