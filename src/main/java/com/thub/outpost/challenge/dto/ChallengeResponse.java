package com.thub.outpost.challenge.dto;

import com.thub.outpost.challenge.entity.Challenge;
import com.thub.outpost.challenge.entity.ChallengeStatus;
import com.thub.outpost.challenge.entity.OfferType;
import com.thub.outpost.lookup.dto.LookupItem;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A challenge as the admin API shows it, including drafts and every detail field.
 * {@link #from} reads the lazy sector, so call it inside a transaction.
 */
public record ChallengeResponse(
        UUID id,
        String corporateName,
        String corporateLogoUrl,
        String title,
        LookupItem sector,
        String theme,
        LocalDate deadline,
        ChallengeStatus status,
        String applyUrl,
        boolean published,
        boolean hasDetail,
        String problemStatement,
        String lookingFor,
        String eligibility,
        String timeline,
        OfferType offerType,
        Instant createdAt,
        Instant updatedAt) {

    public static ChallengeResponse from(Challenge c) {
        return new ChallengeResponse(c.getId(), c.getCorporateName(), c.getCorporateLogoUrl(), c.getTitle(),
                LookupItem.from(c.getSector()), c.getTheme(), c.getDeadline(), c.getStatus(), c.getApplyUrl(),
                c.isPublished(), c.hasDetail(), c.getProblemStatement(), c.getLookingFor(), c.getEligibility(),
                c.getTimeline(), c.getOfferType(), c.getCreatedAt(), c.getUpdatedAt());
    }
}
