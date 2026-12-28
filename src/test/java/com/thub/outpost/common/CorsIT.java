package com.thub.outpost.common;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thub.outpost.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** OP-026: CORS. In the test profile the one allowed origin is http://localhost:3000 (application.yml). */
class CorsIT extends AbstractIntegrationTest {

    private static final String ALLOWED = "http://localhost:3000";

    @Autowired
    MockMvc mockMvc;

    private ResultActions preflight(String origin, String method, String headers) throws Exception {
        var request = options("/api/v1/grants")
                .header(HttpHeaders.ORIGIN, origin)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, method);
        if (headers != null) {
            request.header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, headers);
        }
        return mockMvc.perform(request);
    }

    @Test
    void aPreflightFromTheConfiguredOrigin_isAllowed_withoutAToken() throws Exception {
        preflight(ALLOWED, "GET", "Authorization").andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ALLOWED))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, "Authorization"))
                .andExpect(header().exists(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_MAX_AGE, "3600"));
    }

    @Test
    void thePatchPutAndDeleteMethods_areAllowedForPreflight() throws Exception {
        for (String method : new String[] {"PATCH", "PUT", "DELETE", "POST"}) {
            preflight(ALLOWED, method, "Authorization, Content-Type").andExpect(status().isOk());
        }
    }

    @Test
    void aPreflightFromAnotherOrigin_isBlocked() throws Exception {
        preflight("http://evil.example", "GET", "Authorization").andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void aSimilarLookingOrigin_isBlocked() throws Exception {
        preflight("http://localhost:3000.evil.example", "GET", null).andExpect(status().isForbidden());
        preflight("https://localhost:3000", "GET", null).andExpect(status().isForbidden());
        preflight("http://localhost:3001", "GET", null).andExpect(status().isForbidden());
    }

    @Test
    void aHeaderThatIsNotAllowed_isBlockedEvenFromTheRightOrigin() throws Exception {
        preflight(ALLOWED, "GET", "X-Secret-Header").andExpect(status().isForbidden());
    }

    @Test
    void anActualRequestFromAnotherOrigin_isBlocked_andFromTheRightOrigin_getsTheHeader() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/lookups/stages")
                        .header(HttpHeaders.ORIGIN, "http://evil.example"))
                .andExpect(status().isForbidden());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/lookups/stages")
                        .header(HttpHeaders.ORIGIN, ALLOWED))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ALLOWED));
    }
}
