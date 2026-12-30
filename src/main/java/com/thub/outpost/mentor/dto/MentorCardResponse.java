package com.thub.outpost.mentor.dto;

import com.thub.outpost.mentor.entity.Mentor;
import java.util.List;
import java.util.UUID;

/**
 * One card in the founder mentor listing: only what the card shows. No calendar link, no bio and no status: those
 * belong to the detail page (OP-039). {@code expertise} is the tag names, alphabetical.
 */
public record MentorCardResponse(
        UUID id,
        String name,
        String photoUrl,
        String headline,
        List<String> expertise) {

    public static MentorCardResponse from(Mentor mentor) {
        return new MentorCardResponse(mentor.getId(), mentor.getName(), mentor.getPhotoUrl(), mentor.getHeadline(),
                mentor.getExpertiseNames());
    }
}
