package com.thub.outpost.challenge.repository;

import com.thub.outpost.challenge.entity.Challenge;
import com.thub.outpost.challenge.entity.ChallengeStatus;
import com.thub.outpost.challenge.dto.ChallengeFilter;
import com.thub.outpost.common.ListingSupport;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.data.jpa.domain.Specification;

/**
 * The challenge query rules, built from small pieces. A null argument means "filter not set", and
 * Specification.allOf ignores null entries.
 */
public final class ChallengeSpecifications {

    private ChallengeSpecifications() {
    }

    public static Specification<Challenge> hasStatus(ChallengeStatus status) {
        return status == null ? null : (root, query, cb) -> cb.equal(root.get("status"), status);
    }

    public static Specification<Challenge> hasPublished(Boolean published) {
        return published == null ? null : (root, query, cb) -> cb.equal(root.get("published"), published);
    }

    /** The founder-facing query: published challenges (open AND closed) that match every filter that is set. */
    public static Specification<Challenge> forFilter(ChallengeFilter filter) {
        return Specification.allOf(
                hasPublished(true),
                whenSet(filter.sectorId(), ChallengeSpecifications::hasSector),
                whenSet(ListingSupport.blankToNull(filter.theme()), ChallengeSpecifications::hasTheme),
                whenSet(ListingSupport.blankToNull(filter.corporate()), ChallengeSpecifications::hasCorporate),
                hasStatus(filter.status()),
                whenSet(ListingSupport.blankToNull(filter.q()), ChallengeSpecifications::matchesKeyword));
    }

    public static Specification<Challenge> hasSector(UUID sectorId) {
        return (root, query, cb) -> cb.equal(root.get("sector").get("id"), sectorId);
    }

    /** Exact match: the theme list endpoint gives clients the exact values to send. */
    public static Specification<Challenge> hasTheme(String theme) {
        return (root, query, cb) -> cb.equal(root.get("theme"), theme);
    }

    public static Specification<Challenge> hasCorporate(String corporate) {
        return (root, query, cb) -> cb.equal(root.get("corporateName"), corporate);
    }

    /**
     * Keyword search: the text appears in the title or the problem statement, ignoring case. A challenge without a
     * problem statement (NULL) can still match on its title: a comparison with NULL is just not true for that half.
     * Like the grants search it uses a leading wildcard, which scans the table; fine for a few hundred challenges.
     */
    public static Specification<Challenge> matchesKeyword(String text) {
        String pattern = ListingSupport.containsPattern(text);
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get("title")), pattern, ListingSupport.LIKE_ESCAPE),
                cb.like(cb.lower(root.get("problemStatement")), pattern, ListingSupport.LIKE_ESCAPE));
    }

    private static <V> Specification<Challenge> whenSet(V value, Function<V, Specification<Challenge>> factory) {
        return value == null ? null : factory.apply(value);
    }
}
