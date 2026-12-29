package com.thub.outpost.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.springframework.http.HttpHeaders;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * A MockMvc whose every request carries an ADMIN token, unless the test sets its own Authorization header. For
 * test classes that exercise admin endpoints.
 *
 * <pre>
 * mockMvc = AdminMvc.build(context, auth.newAdminBearer());
 * </pre>
 *
 * Create the admin AFTER cleaning the founder table: cleaning deletes every founder, the admin included.
 */
public final class AdminMvc {

    private AdminMvc() {
    }

    public static MockMvc build(WebApplicationContext context, String adminBearer) {
        return MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .defaultRequest(get("/").header(HttpHeaders.AUTHORIZATION, adminBearer))
                .build();
    }
}
