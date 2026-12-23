package com.thub.outpost.offer.dto;

import com.thub.outpost.offer.entity.Offer;
import com.thub.outpost.offer.entity.OfferCategory;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * An offer as the admin API shows it. {@code expired} is worked out from validUntil and today's date (India time);
 * there is no column for it. {@link #from} reads the lazy partner, so call it inside a transaction.
 */
public record OfferResponse(
        UUID id,
        UUID partnerId,
        String partnerName,
        String headline,
        OfferCategory category,
        String eligibilityNote,
        String whatYouGet,
        String howToClaim,
        String claimUrl,
        String claimCode,
        LocalDate validUntil,
        boolean published,
        boolean expired,
        Instant createdAt,
        Instant updatedAt) {

    public static OfferResponse from(Offer offer, LocalDate today) {
        return new OfferResponse(offer.getId(), offer.getPartner().getId(), offer.getPartner().getName(),
                offer.getHeadline(), offer.getCategory(), offer.getEligibilityNote(), offer.getWhatYouGet(),
                offer.getHowToClaim(), offer.getClaimUrl(), offer.getClaimCode(), offer.getValidUntil(),
                offer.isPublished(), offer.isExpiredOn(today), offer.getCreatedAt(), offer.getUpdatedAt());
    }
}
