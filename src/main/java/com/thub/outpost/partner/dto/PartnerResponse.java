package com.thub.outpost.partner.dto;

import com.thub.outpost.partner.entity.Partner;
import java.time.Instant;
import java.util.UUID;

/** A partner as the admin API shows it. */
public record PartnerResponse(
        UUID id,
        String name,
        String logoUrl,
        String website,
        boolean featured,
        int sortOrder,
        Instant createdAt,
        Instant updatedAt) {

    public static PartnerResponse from(Partner partner) {
        return new PartnerResponse(partner.getId(), partner.getName(), partner.getLogoUrl(), partner.getWebsite(),
                partner.isFeatured(), partner.getSortOrder(), partner.getCreatedAt(), partner.getUpdatedAt());
    }
}
