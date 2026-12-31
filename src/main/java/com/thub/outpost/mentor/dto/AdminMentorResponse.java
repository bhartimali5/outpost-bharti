package com.thub.outpost.mentor.dto;

import com.thub.outpost.mentor.entity.Mentor;
import com.thub.outpost.mentor.entity.MentorLink;
import com.thub.outpost.mentor.entity.MentorStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A mentor as the admin sees it: includes the status, published flag, deleted_at and links. No email: that belongs
 * to the application row. {@link #from} reads the lazy links, so call it inside a transaction.
 */
public record AdminMentorResponse(
        UUID id,
        String name,
        String photoUrl,
        String headline,
        String bio,
        String experience,
        List<String> expertise,
        List<Link> links,
        String calcomUrl,
        MentorStatus status,
        boolean published,
        Instant deletedAt,
        Instant createdAt,
        Instant updatedAt) {

    public record Link(String label, String url) {
        static Link from(MentorLink link) {
            return new Link(link.label(), link.url());
        }
    }

    public static AdminMentorResponse from(Mentor mentor) {
        return new AdminMentorResponse(mentor.getId(), mentor.getName(), mentor.getPhotoUrl(), mentor.getHeadline(),
                mentor.getBio(), mentor.getExperience(), mentor.getExpertiseNames(),
                mentor.getLinks().stream().map(Link::from).toList(), mentor.getCalcomUrl(),
                mentor.getStatus(), mentor.isPublished(), mentor.getDeletedAt(), mentor.getCreatedAt(),
                mentor.getUpdatedAt());
    }
}
