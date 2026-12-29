package com.thub.outpost.common;

import com.thub.outpost.common.error.FieldIssue;
import com.thub.outpost.common.error.ValidationException;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * The small plumbing every founder-facing listing needs, pulled out when challenges (OP-032) needed the same code as
 * grants: a keyword pattern for LIKE and a checked page request. Deliberately two functions, not a framework.
 *
 * Grants take Spring's Pageable (?page=&size=&sort=field,dir). Challenges cannot: their {@code sort} parameter is
 * a keyword (newest or deadline), which Spring's Pageable resolver would misread as a field name. So challenges
 * read page and size themselves and use {@link #pageRequest}.
 */
public final class ListingSupport {

    /** The escape character used in the LIKE patterns built by {@link #containsPattern}. */
    public static final char LIKE_ESCAPE = '\\';

    private ListingSupport() {
    }

    /**
     * A LIKE pattern meaning "contains this text, ignoring case": lower-cased, wrapped in %, with the wildcard
     * characters of the text itself escaped. In a LIKE pattern % and _ are wildcards, so a founder searching for
     * "100%" means the literal percent sign. Without the escaping, "%" would match everything.
     * Pair it with {@code cb.like(cb.lower(column), pattern, ListingSupport.LIKE_ESCAPE)}.
     */
    public static String containsPattern(String text) {
        String lower = text.trim().toLowerCase(Locale.ROOT);
        return "%" + lower.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    public static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    /**
     * A page request with the page and size rules every list shares: page is 0 or more, size is 1 to
     * {@link PageableRules#MAX_PAGE_SIZE}. Anything else is a 400 listing every problem, never a silent change.
     */
    public static Pageable pageRequest(int page, int size, Sort sort) {
        List<FieldIssue> problems = new java.util.ArrayList<>();
        if (page < 0) {
            problems.add(new FieldIssue("page", "must be 0 or more"));
        }
        if (size < 1 || size > PageableRules.MAX_PAGE_SIZE) {
            problems.add(new FieldIssue("size", "must be between 1 and " + PageableRules.MAX_PAGE_SIZE));
        }
        if (!problems.isEmpty()) {
            throw new ValidationException("INVALID_PAGE_REQUEST", "Invalid paging parameters", problems);
        }
        return PageRequest.of(page, size, sort);
    }
}
