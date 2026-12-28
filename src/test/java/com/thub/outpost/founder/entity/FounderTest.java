package com.thub.outpost.founder.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/** Plain unit tests of the Founder entity's own rules. No Spring, no database. */
class FounderTest {

    @ParameterizedTest
    @CsvSource({
            "asha@example.com,asha@example.com",
            "Asha.Rao@Example.COM,asha.rao@example.com",
            "'  asha@example.com  ',asha@example.com"})
    void normalizeEmail_trimsAndLowerCases(String raw, String expected) {
        assertThat(Founder.normalizeEmail(raw)).isEqualTo(expected);
    }

    @Test
    void normalizeEmail_ignoresTheServersDefaultLocale() {
        Locale original = Locale.getDefault();
        try {
            // In Turkish, "I".toLowerCase() is a dotless "ı". With the default locale, INFO would become ınfo.
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertThat(Founder.normalizeEmail("INFO@EXAMPLE.COM")).isEqualTo("info@example.com");
        } finally {
            Locale.setDefault(original);
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void normalizeEmail_rejectsAMissingEmail(String raw) {
        assertThatThrownBy(() -> Founder.normalizeEmail(raw)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aNewFounder_hasANormalizedEmail_andSafeDefaults() {
        Founder founder = new Founder("  Asha@Example.com ", Role.FOUNDER);

        assertThat(founder.getEmail()).isEqualTo("asha@example.com");
        assertThat(founder.getRole()).isEqualTo(Role.FOUNDER);
        assertThat(founder.isEmailVerified()).isFalse();
        assertThat(founder.isOnboarded()).isFalse();
        assertThat(founder.hasPassword()).isFalse();
        assertThat(founder.getIdentities()).isEmpty();
    }

    @Test
    void addIdentity_linksBothSidesOfTheRelationship() {
        Founder founder = new Founder("asha@example.com", Role.FOUNDER);

        FounderIdentity identity = founder.addIdentity(IdentityProvider.GOOGLE, "google-sub-1");

        assertThat(founder.getIdentities()).containsExactly(identity);
        assertThat(identity.getFounder()).isSameAs(founder);
        assertThat(identity.getProvider()).isEqualTo(IdentityProvider.GOOGLE);
        assertThat(identity.getProviderSubject()).isEqualTo("google-sub-1");
    }

    @Test
    void twoNewIdentities_areBothKept_evenThoughTheirHashCodesAreEqual() {
        Founder founder = new Founder("asha@example.com", Role.FOUNDER);

        founder.addIdentity(IdentityProvider.EMAIL, "asha@example.com");
        founder.addIdentity(IdentityProvider.GOOGLE, "google-sub-1");

        assertThat(founder.getIdentities()).hasSize(2);
    }

    @Test
    void removeIdentity_removesOnlyThatProvider() {
        Founder founder = new Founder("asha@example.com", Role.FOUNDER);
        founder.addIdentity(IdentityProvider.EMAIL, "asha@example.com");
        founder.addIdentity(IdentityProvider.GOOGLE, "google-sub-1");

        founder.removeIdentity(IdentityProvider.GOOGLE);

        assertThat(founder.getIdentities()).extracting(FounderIdentity::getProvider)
                .containsExactly(IdentityProvider.EMAIL);
    }

    @Test
    void theIdentitySetCannotBeChangedFromOutside() {
        Founder founder = new Founder("asha@example.com", Role.FOUNDER);

        assertThatThrownBy(() -> founder.getIdentities().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void foundersAreEqualByIdOnly() {
        Founder a = new Founder("a@example.com", Role.FOUNDER);
        Founder b = new Founder("b@example.com", Role.FOUNDER);
        assertThat(a).isNotEqualTo(new Founder("a@example.com", Role.FOUNDER)); // unsaved: never equal

        UUID id = UUID.randomUUID();
        ReflectionTestUtils.setField(a, "id", id);
        ReflectionTestUtils.setField(b, "id", id);
        assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
    }

    @Test
    void aFounderStaysFindableInAHashSet_afterSavingGivesItAnId() {
        Founder founder = new Founder("a@example.com", Role.FOUNDER);
        Set<Founder> set = new HashSet<>(Set.of(founder));

        ReflectionTestUtils.setField(founder, "id", UUID.randomUUID());

        assertThat(set.contains(founder)).isTrue();
    }
}
