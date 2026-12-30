package com.thub.outpost.mentor.repository;

import com.thub.outpost.common.ListingSupport;
import com.thub.outpost.mentor.dto.MentorFilter;
import com.thub.outpost.mentor.entity.ExpertiseTag;
import com.thub.outpost.mentor.entity.Mentor;
import com.thub.outpost.mentor.entity.MentorStatus;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.data.jpa.domain.Specification;

/**
 * The mentor query rules, built from small pieces (the same approach as GrantSpecifications).
 *
 * <b>No duplicate rows from the tag join.</b> A tag filter written as a join would repeat a mentor once per matching
 * tag, and then needs DISTINCT, which also makes the page count wrong. These filters never join the tags into the main
 * query: they ask "is this mentor's id IN (the ids of mentors that have a matching tag)", a sub-select. The main query
 * still returns one row per mentor, so paging and the total are exact.
 */
public final class MentorSpecifications {

    private MentorSpecifications() {
    }

    /** The whole founder-facing query: visible mentors that match every filter that is set. */
    public static Specification<Mentor> forFilter(MentorFilter filter) {
        return Specification.allOf(
                isVisible(),
                whenSet(cleaned(filter.expertise()), MentorSpecifications::hasAnyExpertise),
                whenSet(filter.stageId(), MentorSpecifications::hasStage),
                whenSet(filter.sectorId(), MentorSpecifications::hasSector),
                whenSet(ListingSupport.blankToNull(filter.q()), MentorSpecifications::matchesKeyword));
    }

    /** Only mentors founders may see: published AND approved (the database also forbids published without approved). */
    public static Specification<Mentor> isVisible() {
        return (root, query, cb) -> cb.and(cb.isTrue(root.get("published")),
                cb.equal(root.get("status"), MentorStatus.APPROVED));
    }

    /** ANY of the given tags (OR). For ALL, count the distinct matching tags and compare with names.size(). */
    public static Specification<Mentor> hasAnyExpertise(List<String> names) {
        List<String> lower = names.stream().map(n -> n.toLowerCase(Locale.ROOT)).toList();
        return (root, query, cb) -> {
            Subquery<UUID> withTag = query.subquery(UUID.class);
            Root<Mentor> mentor = withTag.from(Mentor.class);
            var tag = mentor.<Mentor, ExpertiseTag>join("expertise");
            withTag.select(mentor.get("id")).where(cb.lower(tag.<String>get("name")).in(lower));
            return root.get("id").in(withTag);
        };
    }

    public static Specification<Mentor> hasStage(UUID stageId) {
        return (root, query, cb) -> cb.equal(root.get("stage").get("id"), stageId);
    }

    public static Specification<Mentor> hasSector(UUID sectorId) {
        return (root, query, cb) -> cb.equal(root.get("sector").get("id"), sectorId);
    }

    /**
     * Keyword search: the text appears in the name, the headline or ANY tag name, ignoring case. The tag part is the
     * same sub-select as the expertise filter, so it adds no duplicate rows either.
     */
    public static Specification<Mentor> matchesKeyword(String text) {
        String pattern = ListingSupport.containsPattern(text);
        return (root, query, cb) -> {
            Subquery<UUID> withMatchingTag = query.subquery(UUID.class);
            Root<Mentor> mentor = withMatchingTag.from(Mentor.class);
            var tag = mentor.<Mentor, ExpertiseTag>join("expertise");
            withMatchingTag.select(mentor.get("id")).where(
                    cb.like(cb.lower(tag.get("name")), pattern, ListingSupport.LIKE_ESCAPE));
            return cb.or(
                    cb.like(cb.lower(root.get("name")), pattern, ListingSupport.LIKE_ESCAPE),
                    cb.like(cb.lower(root.get("headline")), pattern, ListingSupport.LIKE_ESCAPE),
                    root.get("id").in(withMatchingTag));
        };
    }

    // ---------------------------------------------------------------------------------------------

    private static List<String> cleaned(List<String> names) {
        if (names == null) {
            return null;
        }
        List<String> kept = names.stream().map(ListingSupport::blankToNull).filter(n -> n != null).toList();
        return kept.isEmpty() ? null : kept;
    }

    private static <V> Specification<Mentor> whenSet(V value, Function<V, Specification<Mentor>> factory) {
        return value == null ? null : factory.apply(value);
    }
}
