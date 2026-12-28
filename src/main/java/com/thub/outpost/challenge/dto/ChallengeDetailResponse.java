package com.thub.outpost.challenge.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.thub.outpost.challenge.entity.Challenge;
import com.thub.outpost.challenge.entity.ChallengeStatus;
import com.thub.outpost.challenge.entity.OfferType;
import com.thub.outpost.lookup.dto.LookupItem;
import java.time.LocalDate;
import java.util.UUID;

/**
 * The founder-facing page of one challenge (OP-033). It always has the card fields plus the apply link. The detail
 * section (problemStatement, lookingFor, eligibility, timeline, offerType) is present only when the corporate supplied
 * one: for a challenge with {@code hasDetail = false} those keys are absent from the JSON, so a client shows just the
 * card and the connect action. {@code @JsonInclude(NON_NULL)} does that, and it also leaves out an individual detail
 * field the corporate left empty (for example no timeline).
 *
 * A CLOSED challenge is still shown, with {@code status: CLOSED} and its apply link: the page stays readable and the
 * client decides how to present a closed challenge.
 *
 * Leaves out the admin-only fields (published flag, timestamps). {@link #from} reads the lazy sector, so call it inside
 * a transaction.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ChallengeDetailResponse(
        UUID id,
        String corporateName,
        String logoUrl,
        String title,
        LookupItem sector,
        String theme,
        LocalDate deadline,
        ChallengeStatus status,
        boolean hasDetail,
        String applyUrl,
        String problemStatement,
        String lookingFor,
        String eligibility,
        String timeline,
        OfferType offerType) {

    public static ChallengeDetailResponse from(Challenge c) {
        boolean detail = c.hasDetail();
        return new ChallengeDetailResponse(c.getId(), c.getCorporateName(), c.getCorporateLogoUrl(), c.getTitle(),
                LookupItem.from(c.getSector()), c.getTheme(), c.getDeadline(), c.getStatus(), detail, c.getApplyUrl(),
                detail ? c.getProblemStatement() : null,
                detail ? c.getLookingFor() : null,
                detail ? c.getEligibility() : null,
                detail ? c.getTimeline() : null,
                detail ? c.getOfferType() : null);
    }
}
