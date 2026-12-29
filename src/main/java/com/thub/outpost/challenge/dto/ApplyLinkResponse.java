package com.thub.outpost.challenge.dto;

import com.thub.outpost.challenge.entity.ChallengeStatus;

/** The connect action of a challenge: where to send the founder, and whether the challenge is still open. */
public record ApplyLinkResponse(String applyUrl, ChallengeStatus status) {
}
