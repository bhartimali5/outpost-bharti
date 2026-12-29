package com.thub.outpost.challenge.dto;

import com.thub.outpost.challenge.entity.Challenge;
import com.thub.outpost.challenge.entity.ChallengeStatus;
import com.thub.outpost.lookup.dto.LookupItem;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One card in the founder challenge listing: only what the card shows, nothing internal (no published flag, no
 * timestamps, no detail text, no apply link: that comes from the detail endpoint). A CLOSED challenge is still listed,
 * and {@code status} says so.
 *
 * {@link #from(Challenge)} reads the lazy sector, so call it inside a transaction.
 */
public record ChallengeCardResponse(
        UUID id,
        String corporateName,
        String logoUrl,
        String title,
        LookupItem sector,
        String theme,
        LocalDate deadline,
        ChallengeStatus status,
        boolean hasDetail) {

    public static ChallengeCardResponse from(Challenge c) {
        return new ChallengeCardResponse(c.getId(), c.getCorporateName(), c.getCorporateLogoUrl(), c.getTitle(),
                LookupItem.from(c.getSector()), c.getTheme(), c.getDeadline(), c.getStatus(), c.hasDetail());
    }
}
