package com.thub.outpost.challenge.dto;

import com.thub.outpost.challenge.entity.ChallengeStatus;
import java.util.UUID;

/**
 * The optional filters of the founder challenge listing, bound from the query string:
 * {@code ?sectorId=...&theme=Sustainability&corporate=Tata%20Steel&status=OPEN&q=cold}.
 * Every field is optional (null = "do not filter on this"); the ones given are combined with AND.
 *
 * <ul>
 *   <li>{@code theme} and {@code corporate} are exact matches (case-sensitive). The valid themes come from
 *       GET /api/v1/challenges/themes, so a client picks from a list instead of typing.</li>
 *   <li>{@code q} is a keyword search over the title and the problem statement, ignoring case. A blank q is ignored.</li>
 *   <li>{@code status} is OPEN or CLOSED. Without it both are listed: closed challenges stay browsable, marked.</li>
 * </ul>
 */
public record ChallengeFilter(
        UUID sectorId,
        String theme,
        String corporate,
        ChallengeStatus status,
        String q) {
}
