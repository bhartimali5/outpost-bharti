package com.thub.outpost.grant.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Plain unit tests of the entity's own rules: the derived status and equals/hashCode. */
class GrantTest {

    @Test
    void status_isDerivedFromTheTwoFlags_withExpiredWinning() {
        Grant grant = newGrant();
        assertThat(grant.getStatus()).isEqualTo(GrantStatus.DRAFT);

        grant.publish();
        assertThat(grant.getStatus()).isEqualTo(GrantStatus.PUBLISHED);

        grant.expire();
        assertThat(grant.getStatus()).isEqualTo(GrantStatus.EXPIRED); // still published, but expired wins

        grant.unpublish();
        assertThat(grant.getStatus()).isEqualTo(GrantStatus.EXPIRED); // an expired draft is still EXPIRED
    }

    @Test
    void twoUnsavedGrants_areNeverEqual_evenWithTheSameContent() {
        assertThat(newGrant()).isNotEqualTo(newGrant());
    }

    @Test
    void grantsWithTheSameId_areEqual() {
        UUID id = UUID.randomUUID();
        Grant a = newGrant();
        Grant b = newGrant();
        ReflectionTestUtils.setField(a, "id", id);
        ReflectionTestUtils.setField(b, "id", id);
        b.setName("Different name");

        assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
    }

    @Test
    void aGrantStaysFindableInAHashSet_afterItIsSavedAndGetsAnId() {
        Grant grant = newGrant();
        Set<Grant> set = new HashSet<>();
        set.add(grant);

        ReflectionTestUtils.setField(grant, "id", UUID.randomUUID()); // what saving does

        // With a hash based on the id, this would be false: the object would sit in the wrong bucket.
        assertThat(set.contains(grant)).isTrue();
    }

    private static Grant newGrant() {
        return new Grant("Seed Fund", "DPIIT", IssuingBodyType.CENTRAL, GrantType.GRANT, "s", "https://example.org");
    }
}
