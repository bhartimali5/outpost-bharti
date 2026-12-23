package com.thub.outpost.founder.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.common.error.FieldIssue;
import com.thub.outpost.common.error.ForbiddenException;
import com.thub.outpost.common.error.UnauthorizedException;
import com.thub.outpost.common.error.ValidationException;
import com.thub.outpost.founder.dto.LoginRequest;
import com.thub.outpost.founder.dto.SignupRequest;
import com.thub.outpost.founder.dto.TokenResponse;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.FounderIdentity;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.entity.Role;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.founder.security.TokenService;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The sign-up and login rules, without Spring or a database. A real BCrypt encoder is used (strength 4, the
 * minimum, so the tests stay fast), wrapped in a Mockito spy so tests can check which comparisons ran.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String PASSWORD = "correct horse battery";

    @Mock
    FounderRepository founders;
    @Mock
    FounderAccountService accounts;
    @Mock
    TokenService tokens;
    @Mock
    RefreshTokenService refreshTokens;
    @Mock
    EmailVerificationService emailVerification;
    @Mock
    LoginCodeService loginCodes;

    BCryptPasswordEncoder encoder = spy(new BCryptPasswordEncoder(4));
    AuthService auth;

    @BeforeEach
    void setUp() {
        auth = new AuthService(founders, accounts, encoder, tokens, refreshTokens, emailVerification, loginCodes);
        clearInvocations(encoder); // forget the dummy-hash encode() done by the constructor
    }

    // ---- sign-up ---------------------------------------------------------------------------------

    @Test
    void signup_createsAnUnverifiedFounder_withABcryptHashAndAnEmailIdentity_andStartsVerification() {
        when(accounts.create(any())).thenAnswer(call -> withId(call.getArgument(0)));

        auth.signup(new SignupRequest("Asha@Example.com", PASSWORD));

        ArgumentCaptor<Founder> created = ArgumentCaptor.forClass(Founder.class);
        verify(accounts).create(created.capture());
        Founder founder = created.getValue();
        assertThat(founder.getEmail()).isEqualTo("asha@example.com");
        assertThat(founder.getRole()).isEqualTo(Role.FOUNDER);
        assertThat(founder.isEmailVerified()).isFalse();
        assertThat(founder.isOnboarded()).isFalse();
        assertThat(founder.getPasswordHash()).startsWith("$2a$").isNotEqualTo(PASSWORD);
        assertThat(encoder.matches(PASSWORD, founder.getPasswordHash())).isTrue();
        assertThat(founder.getIdentities()).singleElement().satisfies(identity -> {
            assertThat(identity.getProvider()).isEqualTo(IdentityProvider.EMAIL);
            assertThat(identity.getProviderSubject()).isEqualTo("asha@example.com");
        });
        verify(emailVerification).startFor(founder);
    }

    @Test
    void signup_rejectsAPasswordLongerThan72Bytes_beforeHashing() {
        String tooLong = "é".repeat(37); // 37 characters, but 74 bytes in UTF-8

        assertThatThrownBy(() -> auth.signup(new SignupRequest("a@example.com", tooLong)))
                .isInstanceOfSatisfying(ValidationException.class,
                        e -> assertThat(e.getErrors()).extracting(FieldIssue::field).containsExactly("password"));
        verify(accounts, never()).create(any());
        verify(emailVerification, never()).startFor(any());
    }

    @Test
    void signup_withAnEmailThatBelongsToAnAccountWithAPassword_isAPlain409() {
        when(founders.findByEmail("asha@example.com")).thenReturn(Optional.of(savedFounder(true)));

        assertThatThrownBy(() -> auth.signup(new SignupRequest("Asha@Example.com", PASSWORD)))
                .isInstanceOfSatisfying(ConflictException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("EMAIL_TAKEN");
                    assertThat(e.getMessage()).isEqualTo("An account with this email already exists");
                });
        verify(accounts, never()).create(any());
        verify(emailVerification, never()).startFor(any());
    }

    @Test
    void signup_withAnEmailThatBelongsToAnAccountWithoutAPassword_hintsAtResetPassword() {
        Founder googleOnly = withId(new Founder("asha@example.com", Role.FOUNDER)); // no password hash
        when(founders.findByEmail("asha@example.com")).thenReturn(Optional.of(googleOnly));

        assertThatThrownBy(() -> auth.signup(new SignupRequest("asha@example.com", PASSWORD)))
                .isInstanceOfSatisfying(ConflictException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("EMAIL_TAKEN");
                    assertThat(e.getMessage()).contains("Google or LinkedIn").contains("reset password");
                });
        verify(accounts, never()).create(any());
    }

    // ---- login -----------------------------------------------------------------------------------

    @Test
    void login_withTheRightPasswordAndAVerifiedEmail_returnsATokenPair() {
        Founder founder = savedFounder(true);
        when(founders.findByEmail("asha@example.com")).thenReturn(Optional.of(founder));
        when(tokens.issueAccessToken(founder.getId(), Role.FOUNDER, "asha@example.com")).thenReturn("access");
        when(tokens.accessTokenTtl()).thenReturn(Duration.ofMinutes(15));
        when(refreshTokens.issue(founder)).thenReturn("refresh");

        TokenResponse response = auth.login(new LoginRequest("  ASHA@example.com", PASSWORD));

        assertThat(response).isEqualTo(new TokenResponse("access", "refresh", 900));
    }

    @Test
    void login_withAWrongPassword_is401() {
        when(founders.findByEmail("asha@example.com")).thenReturn(Optional.of(savedFounder(true)));

        assertThatThrownBy(() -> auth.login(new LoginRequest("asha@example.com", "wrong password!!")))
                .isInstanceOfSatisfying(UnauthorizedException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_CREDENTIALS"));
        verify(refreshTokens, never()).issue(any());
    }

    @Test
    void login_withAnUnknownEmail_isTheSame401_andStillRunsOneBcryptComparison() {
        when(founders.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> auth.login(new LoginRequest("nobody@example.com", PASSWORD)))
                .isInstanceOfSatisfying(UnauthorizedException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("INVALID_CREDENTIALS");
                    assertThat(e.getMessage()).isEqualTo("Invalid email or password");
                });
        // Same work as for a real account, so the response time does not reveal that the email is unknown.
        verify(encoder).matches(eq(PASSWORD), anyString());
    }

    @Test
    void login_forAnAccountWithoutAPassword_is401() {
        Founder googleOnly = withId(new Founder("asha@example.com", Role.FOUNDER));
        googleOnly.markEmailVerified();
        when(founders.findByEmail("asha@example.com")).thenReturn(Optional.of(googleOnly));

        assertThatThrownBy(() -> auth.login(new LoginRequest("asha@example.com", PASSWORD)))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void login_withTheRightPasswordButAnUnverifiedEmail_is403() {
        when(founders.findByEmail("asha@example.com")).thenReturn(Optional.of(savedFounder(false)));

        assertThatThrownBy(() -> auth.login(new LoginRequest("asha@example.com", PASSWORD)))
                .isInstanceOfSatisfying(ForbiddenException.class,
                        e -> assertThat(e.getCode()).isEqualTo("EMAIL_NOT_VERIFIED"));
    }

    @Test
    void login_withAWrongPasswordAndAnUnverifiedEmail_is401_notRevealingTheVerificationState() {
        when(founders.findByEmail("asha@example.com")).thenReturn(Optional.of(savedFounder(false)));

        assertThatThrownBy(() -> auth.login(new LoginRequest("asha@example.com", "wrong password!!")))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void login_withAnOverlongPassword_is401_withoutCallingBcrypt() {
        when(founders.findByEmail("asha@example.com")).thenReturn(Optional.of(savedFounder(true)));

        assertThatThrownBy(() -> auth.login(new LoginRequest("asha@example.com", "x".repeat(73))))
                .isInstanceOf(UnauthorizedException.class);
        verify(encoder, never()).matches(anyString(), anyString());
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private Founder savedFounder(boolean verified) {
        Founder founder = withId(new Founder("asha@example.com", Role.FOUNDER));
        founder.setPasswordHash(new BCryptPasswordEncoder(4).encode(PASSWORD));
        if (verified) {
            founder.markEmailVerified();
        }
        return founder;
    }

    private static Founder withId(Founder founder) {
        ReflectionTestUtils.setField(founder, "id", UUID.randomUUID());
        for (FounderIdentity identity : founder.getIdentities()) {
            ReflectionTestUtils.setField(identity, "id", UUID.randomUUID());
        }
        return founder;
    }
}
