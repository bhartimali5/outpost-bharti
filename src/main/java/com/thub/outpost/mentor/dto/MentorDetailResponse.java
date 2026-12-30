package com.thub.outpost.mentor.dto;

import com.thub.outpost.mentor.entity.Mentor;
import com.thub.outpost.mentor.entity.MentorLink;
import java.util.List;
import java.util.UUID;

/**
 * Everything a founder needs before clicking "Book a call" (OP-039). {@code bookingUrl} is the mentor's cal.com page:
 * booking happens there, and Outpost stores nothing about bookings (spec p.3).
 *
 * Leaves out what founders must never see: the status, the published flag and the timestamps. Only approved,
 * published mentors can be shown at all. {@link #from(Mentor)} reads the lazy links, so call it inside a transaction.
 */
public record MentorDetailResponse(
        UUID id,
        String name,
        String photoUrl,
        String headline,
        String bio,
        String experience,
        List<String> expertise,
        List<Link> links,
        String bookingUrl) {

    /** One link on the mentor's profile, in the order T-Hub gave them. */
    public record Link(String label, String url) {
        static Link from(MentorLink link) {
            return new Link(link.label(), link.url());
        }
    }

    public static MentorDetailResponse from(Mentor mentor) {
        return new MentorDetailResponse(mentor.getId(), mentor.getName(), mentor.getPhotoUrl(), mentor.getHeadline(),
                mentor.getBio(), mentor.getExperience(), mentor.getExpertiseNames(),
                mentor.getLinks().stream().map(Link::from).toList(), mentor.getCalcomUrl());
    }
}
