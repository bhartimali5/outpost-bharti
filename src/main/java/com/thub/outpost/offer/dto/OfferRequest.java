package com.thub.outpost.offer.dto;

import com.thub.outpost.offer.entity.OfferCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.validator.constraints.URL;

/**
 * Body of POST (create) and PUT (full replace) for admin offers. Whether an offer is published is not here: it
 * changes only through publish and unpublish.
 *
 * @param partnerId  the partner that makes the offer; it must exist
 * @param claimUrl   optional http(s) address where the founder claims the offer
 * @param claimCode  optional code the founder enters when claiming
 * @param validUntil optional last day the offer can be claimed; left out means it does not expire
 */
public record OfferRequest(
        @NotNull UUID partnerId,
        @NotBlank @Size(max = 255) String headline,
        @NotNull OfferCategory category,
        String eligibilityNote,
        @NotBlank String whatYouGet,
        @NotBlank String howToClaim,
        @Size(max = 2048) @URL(regexp = "^https?://.+") String claimUrl,
        @Size(max = 255) String claimCode,
        LocalDate validUntil) {

    /** A blank optional field (what an empty form input sends) counts as "not given". */
    public OfferRequest {
        eligibilityNote = blankToNull(eligibilityNote);
        claimUrl = blankToNull(claimUrl);
        claimCode = blankToNull(claimCode);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
