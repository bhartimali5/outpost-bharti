package com.thub.outpost.founder.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.common.security.JsonSecurityErrorHandler;
import com.thub.outpost.founder.entity.Role;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * The gate's rules without Spring or a database: who is blocked, and which URLs stay open before onboarding.
 * "Blocked" means the filter wrote a 403 and did not pass the request on to the rest of the chain.
 */
class OnboardingGateFilterTest {

    private final OnboardingGateFilter gate = new OnboardingGateFilter(new JsonSecurityErrorHandler(new ObjectMapper()));

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    // ---- who is gated ----------------------------------------------------------------------------

    @Test
    void aFounderWhoHasNotOnboarded_isBlockedFromTheRestOfTheApi_with403OnboardingRequired() throws Exception {
        signInAs(Role.FOUNDER, false);

        Result result = call("GET", "/api/v1/grants");

        assertThat(result.blocked()).isTrue();
        assertThat(result.response.getStatus()).isEqualTo(403);
        assertThat(result.response.getContentType()).startsWith("application/problem+json");
        assertThat(result.response.getContentAsString())
                .contains("\"code\":\"ONBOARDING_REQUIRED\"")
                .contains("\"status\":403")
                .contains("\"instance\":\"/api/v1/grants\"");
    }

    @Test
    void anOnboardedFounder_passes() throws Exception {
        signInAs(Role.FOUNDER, true);

        assertThat(call("GET", "/api/v1/grants").blocked()).isFalse();
    }

    @Test
    void anAdmin_isNeverGated_evenWithoutOnboarding() throws Exception {
        signInAs(Role.ADMIN, false);

        assertThat(call("GET", "/api/v1/grants").blocked()).isFalse();
        assertThat(call("POST", "/api/v1/admin/grants").blocked()).isFalse();
    }

    @Test
    void anAnonymousRequest_passesToTheAuthorizationRules_whichAnswer401() throws Exception {
        assertThat(call("GET", "/api/v1/grants").blocked()).isFalse();
    }

    @Test
    void aSignInThatIsNotAFounderLogin_isNotGated() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "some-user", null, AuthorityUtils.createAuthorityList("ROLE_USER")));

        assertThat(call("GET", "/api/v1/grants").blocked()).isFalse();
    }

    // ---- what stays open before onboarding -------------------------------------------------------

    @ParameterizedTest(name = "{0} {1} is open")
    @CsvSource({
            "GET,/api/v1/me",
            "POST,/api/v1/me/onboarding",
            "POST,/api/v1/mentors/apply",
            "GET,/api/v1/lookups/stages",
            "GET,/api/v1/lookups/sectors",
            "POST,/api/v1/auth/login",
            "POST,/api/v1/auth/refresh",
            "POST,/api/v1/auth/verify",
            "POST,/api/v1/auth/resend-verification",
            "POST,/api/v1/auth/forgot-password",
            "POST,/api/v1/auth/reset-password",
            "POST,/api/v1/auth/oauth/exchange",
            "GET,/actuator/health",
            "GET,/actuator/health/liveness",
            "GET,/v3/api-docs",
            "GET,/v3/api-docs/swagger-config",
            "GET,/swagger-ui.html",
            "GET,/swagger-ui/index.html"})
    void theseUrlsWorkBeforeOnboarding(String method, String path) throws Exception {
        signInAs(Role.FOUNDER, false);

        assertThat(call(method, path).blocked()).as("%s %s", method, path).isFalse();
    }

    @ParameterizedTest(name = "{0} {1} is blocked")
    @CsvSource({
            "GET,/api/v1/grants",
            "GET,/api/v1/grants/3f2a1b9c-0000-0000-0000-000000000000",
            "GET,/api/v1/me/identities",
            "PATCH,/api/v1/me",
            "PUT,/api/v1/me/password",
            "DELETE,/api/v1/me/identities/GOOGLE",
            "GET,/api/v1/me/onboarding",
            "POST,/api/v1/lookups/stages",
            "DELETE,/api/v1/lookups/stages",
            "POST,/api/v1/me",
            "GET,/api/v1/admin/grants",
            "GET,/api/v1/mentors/apply",
            "GET,/api/v1/anything-else",
            "GET,/api/v1/authentic",
            "GET,/actuator/env"})
    void everythingElseIsBlockedBeforeOnboarding(String method, String path) throws Exception {
        signInAs(Role.FOUNDER, false);

        assertThat(call(method, path).blocked()).as("%s %s", method, path).isTrue();
    }

    @Test
    void theExemptionForMe_isForGetOnly_soALaterProfileEditIsNotAvailableBeforeOnboarding() throws Exception {
        signInAs(Role.FOUNDER, false);

        assertThat(call("GET", "/api/v1/me").blocked()).isFalse();
        assertThat(call("PATCH", "/api/v1/me").blocked()).isTrue();
        assertThat(call("PUT", "/api/v1/me").blocked()).isTrue();
        assertThat(call("DELETE", "/api/v1/me").blocked()).isTrue();
    }

    @Test
    void theMethodComparisonIgnoresCase() throws Exception {
        signInAs(Role.FOUNDER, false);

        assertThat(call("get", "/api/v1/me").blocked()).isFalse();
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private static void signInAs(Role role, boolean onboarded) {
        AuthenticatedFounder principal = new AuthenticatedFounder(UUID.randomUUID(), "asha@example.com", role, onboarded);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.authorities()));
    }

    private Result call(String method, String path) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        gate.doFilter(request, response, chain);
        return new Result(response, chain.getRequest() != null); // a request reaches the chain only if it passed
    }

    private record Result(MockHttpServletResponse response, boolean passed) {
        boolean blocked() {
            return !passed;
        }
    }
}
