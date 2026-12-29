package com.thub.outpost.challenge.dto;

import com.thub.outpost.challenge.entity.ChallengeStatus;
import com.thub.outpost.challenge.entity.OfferType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.validator.constraints.URL;

/**
 * Body of POST (create) and PUT (full replace) for admin challenges. Whether a challenge is published changes only
 * through publish and unpublish.
 *
 * <b>Rules that need more than one field or the database</b> are checked in ChallengeAdminService, which lists every
 * problem at once: the sector must exist and be active, a new deadline cannot be in the past, and the detail section
 * is all-or-nothing (problemStatement and lookingFor are both given or both left out).
 *
 * @param status optional; only meaningful on PUT. Left out keeps the current status. A CLOSED challenge cannot be set
 *               back to OPEN (409): closing is final. Setting CLOSED on an OPEN challenge closes it, like /close.
 */
public record ChallengeRequest(
        @NotBlank @Size(max = 255) String corporateName,
        @Size(max = 2048) @URL(regexp = "^https?://.+") String corporateLogoUrl,
        @NotBlank @Size(max = 255) String title,
        @NotNull UUID sectorId,
        @NotBlank @Size(max = 100) String theme,
        @NotNull LocalDate deadline,
        @NotBlank @Size(max = 2048) @URL(regexp = "^https?://.+") String applyUrl,
        String problemStatement,
        String lookingFor,
        String eligibility,
        String timeline,
        OfferType offerType,
        ChallengeStatus status) {

    /** A blank optional field (what an empty form input sends) counts as "not given". */
    public ChallengeRequest {
        corporateLogoUrl = blankToNull(corporateLogoUrl);
        problemStatement = blankToNull(problemStatement);
        lookingFor = blankToNull(lookingFor);
        eligibility = blankToNull(eligibility);
        timeline = blankToNull(timeline);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
