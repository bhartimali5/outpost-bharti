package com.thub.outpost.founder.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.common.error.ForbiddenException;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.entity.Role;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.founder.security.OAuthProfile;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The founder-lookup and creation rules for Google/LinkedIn sign-in, without Spring or a database. */
@ExtendWith(MockitoExtension.class)
class OAuthAccountServiceTest {

    private static final OAuthProfile ASHA = new OAuthProfile("google-sub-1", "Asha@Gmail.com", true, "Asha Rao");

    @Mock
    FounderRepository founders;
    @Mock
    FounderAccountService accounts;

    OAuthAccountService service;

    @BeforeEach
    void setUp() {
        service = new OAuthAccountService(founders, accounts);
    }

    @Test
    void aNewGoogleAccount_createsAVerifiedNotOnboardedFounder_withTheGoogleIdentity() {
        when(founders.findByIdentity(IdentityProvider.GOOGLE, "google-sub-1")).thenReturn(Optional.empty());
        when(accounts.create(any())).thenAnswer(call -> call.getArgument(0));

        service.findOrCreate(IdentityProvider.GOOGLE, ASHA);

        ArgumentCaptor<Founder> created = ArgumentCaptor.forClass(Founder.class);
        verify(accounts).create(created.capture());
        Founder founder = created.getValue();
        assertThat(founder.getEmail()).isEqualTo("asha@gmail.com");
        assertThat(founder.isEmailVerified()).isTrue(); // Google verified it
        assertThat(founder.isOnboarded()).isFalse();
        assertThat(founder.getRole()).isEqualTo(Role.FOUNDER);
        assertThat(founder.getFounderName()).isEqualTo("Asha Rao");
        assertThat(founder.hasPassword()).isFalse();
        assertThat(founder.getIdentities()).singleElement().satisfies(identity -> {
            assertThat(identity.getProvider()).isEqualTo(IdentityProvider.GOOGLE);
            assertThat(identity.getProviderSubject()).isEqualTo("google-sub-1");
        });
    }

    @Test
    void anAlreadyLinkedGoogleAccount_signsInItsFounder_withoutCreatingAnother() {
        Founder existing = new Founder("asha@gmail.com", Role.FOUNDER);
        when(founders.findByIdentity(IdentityProvider.GOOGLE, "google-sub-1")).thenReturn(Optional.of(existing));

        Founder signedIn = service.findOrCreate(IdentityProvider.GOOGLE, ASHA);

        assertThat(signedIn).isSameAs(existing);
        verify(accounts, never()).create(any());
    }

    @Test
    void matchingIsBySub_notByEmail_soAChangedGoogleEmailStillFindsTheFounder() {
        Founder existing = new Founder("old@gmail.com", Role.FOUNDER);
        when(founders.findByIdentity(IdentityProvider.GOOGLE, "google-sub-1")).thenReturn(Optional.of(existing));

        Founder signedIn = service.findOrCreate(IdentityProvider.GOOGLE,
                new OAuthProfile("google-sub-1", "new@gmail.com", true, "Asha Rao"));

        assertThat(signedIn).isSameAs(existing);
    }

    @Test
    void anUnverifiedEmail_is403_andNothingIsLookedUpOrCreated() {
        assertThatThrownBy(() -> service.findOrCreate(IdentityProvider.GOOGLE,
                new OAuthProfile("google-sub-1", "asha@gmail.com", false, "Asha Rao")))
                .isInstanceOfSatisfying(ForbiddenException.class,
                        e -> assertThat(e.getCode()).isEqualTo("PROVIDER_EMAIL_NOT_VERIFIED"));
        verify(founders, never()).findByIdentity(any(), any());
        verify(accounts, never()).create(any());
    }

    @Test
    void aMissingEmail_is403() {
        assertThatThrownBy(() -> service.findOrCreate(IdentityProvider.GOOGLE,
                new OAuthProfile("google-sub-1", null, true, "Asha Rao")))
                .isInstanceOf(ForbiddenException.class);
    }

    // ---- OP-022: account linking -----------------------------------------------------------------

    @Test
    void anExistingVerifiedFounderWithTheSameEmail_getsTheGoogleIdentityLinked_notADuplicate() {
        Founder existing = verifiedFounder("asha@gmail.com");
        when(founders.findByIdentity(IdentityProvider.GOOGLE, "google-sub-1")).thenReturn(Optional.empty());
        when(founders.findByEmail("asha@gmail.com")).thenReturn(Optional.of(existing));

        Founder signedIn = service.findOrCreate(IdentityProvider.GOOGLE, ASHA);

        assertThat(signedIn).isSameAs(existing);
        verify(accounts).linkIdentity(existing, IdentityProvider.GOOGLE, "google-sub-1");
        verify(accounts, never()).create(any());
    }

    @Test
    void theEmailIsLookedUpInItsNormalizedForm() {
        when(founders.findByIdentity(any(), any())).thenReturn(Optional.empty());
        when(founders.findByEmail("asha@gmail.com")).thenReturn(Optional.of(verifiedFounder("asha@gmail.com")));

        service.findOrCreate(IdentityProvider.GOOGLE, new OAuthProfile("sub-1", "  ASHA@Gmail.COM ", true, "Asha"));

        verify(founders).findByEmail("asha@gmail.com");
    }

    @Test
    void anUnverifiedExistingAccount_isNeverLinked_403EmailUnverifiedLink() {
        Founder unverified = new Founder("asha@gmail.com", Role.FOUNDER); // signed up by email, never verified
        when(founders.findByIdentity(any(), any())).thenReturn(Optional.empty());
        when(founders.findByEmail("asha@gmail.com")).thenReturn(Optional.of(unverified));

        assertThatThrownBy(() -> service.findOrCreate(IdentityProvider.GOOGLE, ASHA))
                .isInstanceOfSatisfying(ForbiddenException.class,
                        e -> assertThat(e.getCode()).isEqualTo("EMAIL_UNVERIFIED_LINK"));
        verify(accounts, never()).linkIdentity(any(), any(), any());
        verify(accounts, never()).create(any());
    }

    @Test
    void aFounderWhoAlreadyHasAGoogleLogin_doesNotGetASecondOne_409ProviderAlreadyLinked() {
        Founder existing = verifiedFounder("asha@gmail.com");
        existing.addIdentity(IdentityProvider.GOOGLE, "google-sub-OLD");
        when(founders.findByIdentity(IdentityProvider.GOOGLE, "google-sub-1")).thenReturn(Optional.empty());
        when(founders.findByEmail("asha@gmail.com")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.findOrCreate(IdentityProvider.GOOGLE, ASHA))
                .isInstanceOfSatisfying(ConflictException.class,
                        e -> assertThat(e.getCode()).isEqualTo("PROVIDER_ALREADY_LINKED"));
        verify(accounts, never()).linkIdentity(any(), any(), any());
    }

    @Test
    void aFounderWithAnEmailLoginButNoGoogle_canLinkGoogle() {
        Founder existing = verifiedFounder("asha@gmail.com");
        existing.addIdentity(IdentityProvider.EMAIL, "asha@gmail.com");
        when(founders.findByIdentity(any(), any())).thenReturn(Optional.empty());
        when(founders.findByEmail("asha@gmail.com")).thenReturn(Optional.of(existing));

        service.findOrCreate(IdentityProvider.GOOGLE, ASHA);

        verify(accounts).linkIdentity(existing, IdentityProvider.GOOGLE, "google-sub-1");
    }

    @Test
    void whenTheSubIsKnown_theEmailIsNotEvenLookedUp() {
        Founder existing = verifiedFounder("old@gmail.com");
        when(founders.findByIdentity(IdentityProvider.GOOGLE, "google-sub-1")).thenReturn(Optional.of(existing));

        service.findOrCreate(IdentityProvider.GOOGLE, ASHA);

        verify(founders, never()).findByEmail(any());
    }

    @ParameterizedTest
    @EnumSource(value = IdentityProvider.class, names = {"GOOGLE", "LINKEDIN"})
    void theProviderIsAParameter_sameRulesForEveryProvider(IdentityProvider provider) {
        when(founders.findByIdentity(provider, "sub-1")).thenReturn(Optional.empty());
        when(accounts.create(any())).thenAnswer(call -> call.getArgument(0));

        Founder created = service.findOrCreate(provider, new OAuthProfile("sub-1", "a@example.com", true, "A"));

        assertThat(created.getIdentities()).singleElement()
                .satisfies(identity -> assertThat(identity.getProvider()).isEqualTo(provider));
    }

    private static Founder verifiedFounder(String email) {
        Founder founder = new Founder(email, Role.FOUNDER);
        founder.markEmailVerified();
        return founder;
    }
}
