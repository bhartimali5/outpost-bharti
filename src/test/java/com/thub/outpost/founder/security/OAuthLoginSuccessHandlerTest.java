package com.thub.outpost.founder.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.common.error.ForbiddenException;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.entity.Role;
import com.thub.outpost.founder.service.LoginCodeService;
import com.thub.outpost.founder.service.OAuthAccountService;
import com.thub.outpost.support.FakeOAuthLogins;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * OP-020's unit test of the success handler with a fake OidcUser: what Google says goes to the account service,
 * and the browser is redirected with a login code, or with ?error=CODE when sign-in is refused.
 */
@ExtendWith(MockitoExtension.class)
class OAuthLoginSuccessHandlerTest {

    private static final String CALLBACK = "http://localhost:3000/oauth/callback";

    @Mock
    OAuthAccountService accounts;
    @Mock
    LoginCodeService loginCodes;

    OAuthLoginSuccessHandler handler;
    MockHttpServletRequest request = new MockHttpServletRequest();
    MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void setUp() {
        OAuthRedirects redirects = new OAuthRedirects(new OAuthProperties(CALLBACK, Duration.ofMinutes(1)));
        handler = new OAuthLoginSuccessHandler(accounts, loginCodes, redirects);
    }

    @Test
    void passesWhatGoogleSaid_toTheAccountService() throws Exception {
        Founder founder = new Founder("asha@gmail.com", Role.FOUNDER);
        when(accounts.findOrCreate(eq(IdentityProvider.GOOGLE), any())).thenReturn(founder);
        when(loginCodes.issue(founder)).thenReturn("code-123");

        handler.onAuthenticationSuccess(request, response,
                FakeOAuthLogins.google("google-sub-1", "asha@gmail.com", true, "Asha Rao"));

        ArgumentCaptor<OAuthProfile> profile = ArgumentCaptor.forClass(OAuthProfile.class);
        verify(accounts).findOrCreate(eq(IdentityProvider.GOOGLE), profile.capture());
        assertThat(profile.getValue()).isEqualTo(new OAuthProfile("google-sub-1", "asha@gmail.com", true, "Asha Rao"));
    }

    @Test
    void redirectsToTheFrontend_withAOneTimeCode_neverWithTokens() throws Exception {
        Founder founder = new Founder("asha@gmail.com", Role.FOUNDER);
        when(accounts.findOrCreate(any(), any())).thenReturn(founder);
        when(loginCodes.issue(founder)).thenReturn("code-123");

        handler.onAuthenticationSuccess(request, response,
                FakeOAuthLogins.google("google-sub-1", "asha@gmail.com", true, "Asha Rao"));

        assertThat(response.getRedirectedUrl()).isEqualTo(CALLBACK + "?code=code-123");
    }

    @Test
    void aRefusal_redirectsWithItsErrorCode_andIssuesNoLoginCode() throws Exception {
        when(accounts.findOrCreate(any(), any()))
                .thenThrow(new ForbiddenException("PROVIDER_EMAIL_NOT_VERIFIED", "no verified email"));

        handler.onAuthenticationSuccess(request, response,
                FakeOAuthLogins.google("google-sub-1", "asha@gmail.com", false, "Asha Rao"));

        assertThat(response.getRedirectedUrl()).isEqualTo(CALLBACK + "?error=PROVIDER_EMAIL_NOT_VERIFIED");
        verify(loginCodes, never()).issue(any());
    }

    @Test
    void aConflict_redirectsWithItsErrorCode() throws Exception {
        when(accounts.findOrCreate(any(), any())).thenThrow(new ConflictException("EMAIL_TAKEN", "taken"));

        handler.onAuthenticationSuccess(request, response,
                FakeOAuthLogins.google("google-sub-1", "asha@gmail.com", true, "Asha Rao"));

        assertThat(response.getRedirectedUrl()).isEqualTo(CALLBACK + "?error=EMAIL_TAKEN");
    }

    @Test
    void anUnexpectedError_redirectsWithAGenericErrorCode() throws Exception {
        when(accounts.findOrCreate(any(), any())).thenThrow(new IllegalStateException("database is down"));

        handler.onAuthenticationSuccess(request, response,
                FakeOAuthLogins.google("google-sub-1", "asha@gmail.com", true, "Asha Rao"));

        assertThat(response.getRedirectedUrl()).isEqualTo(CALLBACK + "?error=OAUTH_FAILED")
                .doesNotContain("database");
    }

    @Test
    void anEmailVerifiedClaimSentAsText_isUnderstoodToo() throws Exception {
        when(accounts.findOrCreate(any(), any())).thenReturn(new Founder("a@example.com", Role.FOUNDER));
        when(loginCodes.issue(any())).thenReturn("code");

        handler.onAuthenticationSuccess(request, response,
                FakeOAuthLogins.google("sub-1", "a@example.com", "true", "A"));

        ArgumentCaptor<OAuthProfile> profile = ArgumentCaptor.forClass(OAuthProfile.class);
        verify(accounts).findOrCreate(any(), profile.capture());
        assertThat(profile.getValue().emailVerified()).isTrue();
    }

    @Test
    void anUnknownProvider_isNotGuessed() throws Exception {
        handler.onAuthenticationSuccess(request, response,
                FakeOAuthLogins.login("github", "sub-1", "a@example.com", true, "A"));

        assertThat(response.getRedirectedUrl()).isEqualTo(CALLBACK + "?error=OAUTH_FAILED");
        verify(accounts, never()).findOrCreate(any(), any());
    }

    @Test
    void theHandshakeSessionIsEnded() throws Exception {
        when(accounts.findOrCreate(any(), any())).thenReturn(new Founder("a@example.com", Role.FOUNDER));
        when(loginCodes.issue(any())).thenReturn("code");
        var session = request.getSession(true);

        handler.onAuthenticationSuccess(request, response,
                FakeOAuthLogins.google("sub-1", "a@example.com", true, "A"));

        assertThat(((org.springframework.mock.web.MockHttpSession) session).isInvalid()).isTrue();
    }
}
