package com.thub.outpost.mentor.dto;

import java.util.List;
import java.util.UUID;

/**
 * The optional filters of the founder mentor listing, bound from the query string:
 * {@code ?expertise=Pricing&expertise=Fundraising&stageId=...&sectorId=...&q=asha}.
 * Every field is optional (null or empty = "do not filter on this"); the filters that are given combine with AND.
 *
 * <ul>
 *   <li>{@code expertise} is repeatable: the mentor must have ANY of the given tags (a mentor with Pricing OR
 *       Fundraising matches). A founder picking several topics wants to see people who cover at least one of them;
 *       requiring ALL would leave a long selection with no results. Switching to ALL is a one-line change in
 *       MentorSpecifications. Tag names are matched ignoring case. A name that is not a tag matches nothing.</li>
 *   <li>{@code stageId} and {@code sectorId}: the mentor's focus stage/sector. A mentor with no stage (or sector) set
 *       never matches a stage (or sector) filter.</li>
 *   <li>{@code q} is a keyword search over the name, the headline and the tag names, ignoring case. Blank is ignored.</li>
 * </ul>
 */
public record MentorFilter(
        List<String> expertise,
        UUID stageId,
        UUID sectorId,
        String q) {
}
