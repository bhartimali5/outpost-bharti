package com.thub.outpost.partner.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.URL;

/**
 * Body of POST (create) and PUT (full replace) for admin partners. Whether a partner is featured is not here: it
 * changes only through the feature and unfeature endpoints.
 *
 * @param logoUrl   optional http(s) address of the logo image
 * @param website   optional http(s) address of the partner's site
 * @param sortOrder position among partners (lowest first); left out means 0
 */
public record PartnerRequest(
        @NotBlank @Size(max = 255) String name,
        @Size(max = 2048) @URL(regexp = "^https?://.+") String logoUrl,
        @Size(max = 2048) @URL(regexp = "^https?://.+") String website,
        @PositiveOrZero Integer sortOrder) {

    /** A blank URL field (what an empty form input sends) counts as "not given", as in onboarding. */
    public PartnerRequest {
        logoUrl = logoUrl == null || logoUrl.isBlank() ? null : logoUrl.trim();
        website = website == null || website.isBlank() ? null : website.trim();
    }
}
